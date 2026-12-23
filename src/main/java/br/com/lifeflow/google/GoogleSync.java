package br.com.lifeflow.google;

import br.com.lifeflow.event.Event;
import br.com.lifeflow.event.EventRepository;
import br.com.lifeflow.event.EventService;
import br.com.lifeflow.event.EventStatus;
import br.com.lifeflow.google.GoogleLink.Origin;
import br.com.lifeflow.recurrence.OccurrenceState;
import br.com.lifeflow.recurrence.OccurrenceStateRepository;
import br.com.lifeflow.recurrence.RecurrenceRule;
import br.com.lifeflow.recurrence.RecurrenceService;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Uma rodada de sincronização entre os compromissos do app e a agenda principal do Google, numa janela que vai de
 * um mês atrás a seis meses à frente.
 *
 * <p>Cada par ligado guarda como estava na última rodada; comparando com os dois lados se sabe quem mudou. Nada é
 * apagado por causa de uma resposta incompleta: se a lista falhar, a rodada para antes de mexer em qualquer coisa.
 * O trabalho é gravado item a item, então uma rodada interrompida continua de onde parou na próxima.
 */
@Component
class GoogleSync {

    static final int PAST_DAYS = 30;
    static final int FUTURE_DAYS = 180;
    /** O pedido do site não pode ficar aberto indefinidamente; o que sobrar fica para a chamada seguinte. */
    private static final Duration BUDGET = Duration.ofSeconds(40);
    private static final Logger log = LoggerFactory.getLogger(GoogleSync.class);

    /** {@code pending}: acabou o tempo e ainda há o que fazer. */
    record Result(int imported, int sent, int updated, int removed, int failed, boolean pending) { }

    private record Key(UUID eventId, LocalDate occurrence) { }

    private record Local(Key key, EventFields fields, boolean cancelled) { }

    private static final class Run {
        UUID userId;
        String token;
        ZoneId zone;
        GoogleClient client;
        final long deadline = System.nanoTime() + BUDGET.toNanos();
        int imported;
        int sent;
        int updated;
        int removed;
        int failed;
        boolean pending;

        /** Verdadeiro quando ainda dá tempo de fazer mais uma chamada. */
        boolean time() {
            if (System.nanoTime() < deadline) return true;
            pending = true;
            return false;
        }
    }

    private final EventRepository events;
    private final EventService eventService;
    private final RecurrenceService recurrence;
    private final OccurrenceStateRepository states;
    private final GoogleLinkRepository links;
    private final ObjectMapper mapper;
    private final TransactionTemplate tx;

    GoogleSync(EventRepository events, EventService eventService, RecurrenceService recurrence, OccurrenceStateRepository states,
               GoogleLinkRepository links, ObjectMapper mapper, PlatformTransactionManager transactions) {
        this.events = events;
        this.eventService = eventService;
        this.recurrence = recurrence;
        this.states = states;
        this.links = links;
        this.mapper = mapper;
        this.tx = new TransactionTemplate(transactions);
    }

    Result run(UUID userId, GoogleClient client, String accessToken, ZoneId zone, LocalDate today) {
        Run run = new Run();
        run.userId = userId;
        run.client = client;
        run.token = accessToken;
        run.zone = zone;
        LocalDate from = today.minusDays(PAST_DAYS);
        LocalDate to = today.plusDays(FUTURE_DAYS);

        Map<String, RemoteEvent> remote = new LinkedHashMap<>();
        client.list(accessToken, from, to, zone).events().forEach(e -> remote.put(e.id(), e));
        List<GoogleLink> known = links.findByUserId(userId);
        Map<Key, Local> window = locals(userId, from, to);

        // Primeiro tudo o que já tem par: nada disso pode ser importado nem enviado de novo, mesmo se o tempo acabar.
        Set<Key> handled = new HashSet<>();
        Set<String> linked = new HashSet<>();
        List<GoogleLink> pairs = new ArrayList<>();
        for (GoogleLink stored : known) {
            GoogleLink link = followSeries(userId, stored);
            pairs.add(link);
            linked.add(link.getGoogleEventId());
            handled.add(new Key(link.getEventId(), link.getOccurrenceDate()));
        }
        for (GoogleLink link : pairs) {
            if (link.isIgnored()) continue;
            Key key = new Key(link.getEventId(), link.getOccurrenceDate());
            Local found = window.containsKey(key) ? window.get(key) : local(userId, key);
            // Cancelado no app sai do Google quando foi o app que colocou lá.
            Local local = found != null && found.cancelled() && link.getOrigin() == Origin.APP ? null : found;
            // O que já passou da janela é histórico: não se mexe.
            if (link.getEventDate().isBefore(from) && (local == null || local.fields().date().isBefore(from))) continue;
            if (!run.time()) break;
            attempt(run, () -> pair(run, link, local, remote.get(link.getGoogleEventId())));
        }

        Map<String, Local> unlinked = new HashMap<>();
        window.forEach((key, local) -> {
            if (!handled.contains(key)) unlinked.put(googleId(userId, key), local);
        });
        for (RemoteEvent event : remote.values()) {
            if (linked.contains(event.id())) continue;
            if (!run.time()) break;
            Local same = unlinked.remove(event.id());
            if (same != null) attempt(run, () -> adopt(run, same, event));
            // Criado pelo app e sem par aqui: sobra de um compromisso já apagado; não volta como novo.
            else if (!(event.createdByApp() && event.id().startsWith("cg")) && event.importable()) attempt(run, () -> importNew(run, event));
        }

        for (Map.Entry<String, Local> entry : unlinked.entrySet()) {
            Local local = entry.getValue();
            if (local.cancelled() || linked.contains(entry.getKey()) || remote.containsKey(entry.getKey())) continue;
            if (!run.time()) break;
            attempt(run, () -> send(run, entry.getKey(), local));
        }
        return new Result(run.imported, run.sent, run.updated, run.removed, run.failed, run.pending);
    }

    /** Falha em um compromisso não derruba os outros; falha do Google como um todo derruba a rodada. */
    private void attempt(Run run, Runnable step) {
        try {
            step.run();
        } catch (GoogleException e) {
            if (e.stopsEverything()) throw e;
            run.failed++;
            log.warn("Google recusou um compromisso: {} {}", e.status(), e.reason());
        } catch (RuntimeException e) {
            run.failed++;
            log.error("Falha ao sincronizar um compromisso", e);
        }
    }

    /** Um par já ligado: decide o que fazer conforme o que ainda existe de cada lado. */
    private void pair(Run run, GoogleLink link, Local local, RemoteEvent listed) {
        String id = link.getGoogleEventId();
        // Fora da lista pode ser apagado ou só movido para fora da janela: pergunta por ele antes de concluir.
        RemoteEvent event = listed != null ? listed : run.client.find(run.token, id, run.zone).orElse(null);

        if (local == null) {
            if (event == null) {
                links.delete(link);
            } else if (link.getOrigin() == Origin.APP || event.writable()) {
                run.client.delete(run.token, id);
                links.delete(link);
                run.removed++;
            } else {
                link.ignore();
                links.save(link);
            }
            return;
        }
        if (event == null) {
            tx.executeWithoutResult(status -> {
                if (eventService.removeExternal(run.userId, local.key().eventId(), local.key().occurrence())) {
                    links.delete(link);
                    run.removed++;
                } else {
                    link.ignore();
                    links.save(link);
                }
            });
            return;
        }

        EventFields base = read(link.getSnapshot());
        EventFields here = local.fields();
        EventFields there = event.fields();
        boolean writable = link.getOrigin() == Origin.APP || event.writable();
        EventFields merged = writable ? EventFields.merge(base, here, there) : there;

        if (!merged.equals(there)) {
            run.client.patch(run.token, id, changes(event, there, merged));
            run.updated++;
        }
        if (!merged.equals(here)) {
            tx.executeWithoutResult(status -> {
                UUID eventId = eventService.updateExternal(run.userId, local.key().eventId(), local.key().occurrence(), merged.toExternal());
                if (!eventId.equals(local.key().eventId())) link.pointTo(eventId, null);
                link.synced(merged.date(), write(merged));
                links.save(link);
            });
            run.updated++;
        } else if (!merged.equals(base) || !merged.date().equals(link.getEventDate())) {
            link.synced(merged.date(), write(merged));
            links.save(link);
        }
    }

    private static Map<String, Object> changes(RemoteEvent event, EventFields there, EventFields merged) {
        Map<String, Object> out = new HashMap<>();
        if (!merged.title().equals(there.title())) out.put("summary", merged.title());
        if (!Objects.equals(merged.description(), there.description())) out.put("description", Objects.toString(merged.description(), ""));
        if (!Objects.equals(merged.location(), there.location())) out.put("location", Objects.toString(merged.location(), ""));
        if (!merged.sameSchedule(there)) out.putAll(event.moved(there, merged));
        return out;
    }

    private void importNew(Run run, RemoteEvent event) {
        EventFields fields = event.fields();
        LocalDate lastDay = event.lastDay();
        String notes = lastDay == null ? null
                : "No Google Agenda este compromisso vai até " + lastDay.format(DateTimeFormatter.ofPattern("dd/MM/yyyy")) + ".";
        tx.executeWithoutResult(status -> {
            UUID eventId = eventService.createExternal(run.userId, fields.toExternal(), notes);
            links.save(new GoogleLink(run.userId, eventId, null, event.id(), Origin.GOOGLE, fields.date(), write(fields)));
        });
        run.imported++;
    }

    /** O evento já está no Google mas a ligação se perdeu (queda no meio do envio): religa em vez de duplicar. */
    private void adopt(Run run, Local local, RemoteEvent event) {
        if (local.cancelled()) {
            run.client.delete(run.token, event.id());
            run.removed++;
            return;
        }
        if (!local.fields().equals(event.fields())) {
            run.client.patch(run.token, event.id(), changes(event, event.fields(), local.fields()));
        }
        link(run, event.id(), local);
    }

    private void send(Run run, String id, Local local) {
        EventFields fields = local.fields();
        Map<String, Object> body = new HashMap<>(RemoteEvent.times(fields, run.zone));
        // Os nulos só fazem sentido ao alterar; ao criar, vão apenas os campos preenchidos.
        body.values().forEach(side -> ((Map<?, ?>) side).values().removeIf(Objects::isNull));
        body.put("id", id);
        body.put("summary", fields.title());
        body.put("description", Objects.toString(fields.description(), ""));
        body.put("location", Objects.toString(fields.location(), ""));
        body.put("extendedProperties", Map.of("private", Map.of(RemoteEvent.APP_MARK, "1")));
        try {
            run.client.insert(run.token, body);
        } catch (GoogleException e) {
            if (e.status() != 409) throw e;
            // O Google guarda o id de um evento apagado: regravar o traz de volta.
            body.remove("id");
            body.put("status", "confirmed");
            run.client.patch(run.token, id, body);
        }
        link(run, id, local);
        run.sent++;
    }

    private void link(Run run, String googleId, Local local) {
        links.save(new GoogleLink(run.userId, local.key().eventId(), local.key().occurrence(), googleId, Origin.APP,
                local.fields().date(), write(local.fields())));
    }

    /** Um compromisso ligado que passou a repetir continua ligado à primeira data da série. */
    private GoogleLink followSeries(UUID userId, GoogleLink link) {
        if (link.getOccurrenceDate() != null) return link;
        Event e = events.findByIdAndUserId(link.getEventId(), userId).orElse(null);
        if (e == null || e.getRecurrenceRuleId() == null) return link;
        RecurrenceRule rule = recurrence.require(userId, e.getRecurrenceRuleId());
        LocalDate first = recurrence.expand(rule, rule.getStartDate(), rule.getStartDate().plusYears(4)).stream().findFirst().orElse(null);
        if (first == null) return link;
        link.pointTo(e.getId(), first);
        return links.save(link);
    }

    /** Todos os compromissos da janela; em séries, uma entrada por data. */
    private Map<Key, Local> locals(UUID userId, LocalDate from, LocalDate to) {
        Map<Key, Local> out = new LinkedHashMap<>();
        for (Event e : events.findByUserId(userId)) {
            if (e.getRecurrenceRuleId() == null) {
                if (e.getEventDate().isBefore(from) || e.getEventDate().isAfter(to)) continue;
                Key key = new Key(e.getId(), null);
                out.put(key, new Local(key, fields(e, e.getEventDate()), e.getStatus() == EventStatus.CANCELED));
            } else {
                RecurrenceRule rule = recurrence.require(userId, e.getRecurrenceRuleId());
                Set<LocalDate> cancelled = cancelledDates(e.getId());
                for (LocalDate date : recurrence.expand(rule, from, to)) {
                    Key key = new Key(e.getId(), date);
                    out.put(key, new Local(key, fields(e, date), cancelled.contains(date)));
                }
            }
        }
        return out;
    }

    /** Um compromisso fora da janela; nulo quando não existe mais. */
    private Local local(UUID userId, Key key) {
        Event e = events.findByIdAndUserId(key.eventId(), userId).orElse(null);
        if (e == null) return null;
        if (e.getRecurrenceRuleId() == null) {
            return key.occurrence() != null ? null : new Local(key, fields(e, e.getEventDate()), e.getStatus() == EventStatus.CANCELED);
        }
        if (key.occurrence() == null || !recurrence.occursOn(recurrence.require(userId, e.getRecurrenceRuleId()), key.occurrence())) return null;
        return new Local(key, fields(e, key.occurrence()), cancelledDates(e.getId()).contains(key.occurrence()));
    }

    private Set<LocalDate> cancelledDates(UUID eventId) {
        Set<LocalDate> dates = new HashSet<>();
        for (OccurrenceState s : states.findByItemTypeAndItemId("EVENT", eventId)) {
            if (EventStatus.CANCELED.name().equals(s.getStatus())) dates.add(s.getOccurrenceDate());
        }
        return dates;
    }

    private static EventFields fields(Event e, LocalDate date) {
        return new EventFields(e.getTitle(), e.getDescription(), date, e.getStartTime(), e.getEndTime(), e.isAllDay(), e.getLocation());
    }

    /** Id que o app escolhe para o evento no Google: sempre o mesmo para o mesmo compromisso (base32hex). */
    private static String googleId(UUID userId, Key key) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256")
                    .digest((userId + "|" + key.eventId() + "|" + key.occurrence()).getBytes(StandardCharsets.UTF_8));
            return "cg" + new BigInteger(1, hash).toString(32);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private String write(EventFields fields) {
        try {
            return mapper.writeValueAsString(fields);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    private EventFields read(String snapshot) {
        try {
            return mapper.readValue(snapshot, EventFields.class);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }
}
