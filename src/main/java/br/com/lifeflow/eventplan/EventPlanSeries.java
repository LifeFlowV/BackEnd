package br.com.lifeflow.eventplan;

import br.com.lifeflow.recurrence.OccurrenceStateRepository;
import br.com.lifeflow.recurrence.RecurrenceRule;
import br.com.lifeflow.recurrence.RecurrenceService;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.function.Predicate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Mantém o planejamento junto da data certa quando um evento ou uma série muda. Chamado pelo serviço de eventos,
 * sempre dentro da transação dele.
 */
@Component
@Transactional(propagation = Propagation.MANDATORY)
public class EventPlanSeries {

    /** Quantos dias uma data pode andar e ainda ser considerada "a mesma" repetição (menos que uma semana). */
    private static final int NEARBY_DAYS = 6;

    private final EventCostItemRepository items;
    private final EventReserveEntryRepository reserves;
    private final RecurrenceService recurrence;
    private final OccurrenceStateRepository states;

    public EventPlanSeries(EventCostItemRepository items, EventReserveEntryRepository reserves, RecurrenceService recurrence,
                           OccurrenceStateRepository states) {
        this.items = items;
        this.reserves = reserves;
        this.recurrence = recurrence;
        this.states = states;
    }

    /** O evento passou a repetir: o que estava planejado fica na primeira data da série. */
    public void becameSeries(UUID userId, UUID eventId, RecurrenceRule rule, LocalDate eventDate) {
        LocalDate first = recurrence.expand(rule, eventDate, eventDate.plusYears(4)).stream().findFirst().orElse(eventDate);
        move(userId, eventId, date -> date == null, eventId, date -> first);
    }

    /** Uma repetição virou um evento avulso ("somente esta"). */
    public void detached(UUID userId, UUID seriesId, LocalDate occurrence, UUID singleId) {
        move(userId, seriesId, occurrence::equals, singleId, date -> null);
    }

    /** A regra mudou ("todas"): datas em aberto que saíram da série vão para a repetição mais próxima. */
    public void ruleChanged(UUID userId, UUID eventId, RecurrenceRule rule) {
        relocate(userId, eventId, eventId, rule, open(userId, eventId, date -> date != null));
    }

    /** "Esta e as próximas": o planejamento dessas datas passa para a nova série. */
    public void split(UUID userId, UUID oldId, LocalDate occurrence, UUID newId, RecurrenceRule newRule) {
        Set<LocalDate> moving = new TreeSet<>(planned(userId, oldId));
        moving.removeIf(date -> date.isBefore(occurrence));
        relocate(userId, oldId, newId, newRule, moving);
    }

    /** A repetição foi excluída: o planejamento dela sai junto, como acontece ao excluir um evento avulso. */
    public void removed(UUID userId, UUID eventId, LocalDate occurrence) {
        remove(userId, eventId, occurrence::equals);
    }

    public void removedFrom(UUID userId, UUID eventId, LocalDate from) {
        remove(userId, eventId, date -> date != null && !date.isBefore(from));
    }

    /** Há custo ou reserva nessa data? Data nula = evento sem repetição (qualquer registro conta). */
    public boolean hasPlan(UUID userId, UUID eventId, LocalDate occurrence) {
        return items.findByUserIdAndEventIdOrderByCreatedAtAsc(userId, eventId).stream()
                .anyMatch(i -> occurrence == null || occurrence.equals(i.getOccurrenceDate()))
                || reserves.findByUserIdAndEventId(userId, eventId).stream()
                        .anyMatch(r -> occurrence == null || occurrence.equals(r.getOccurrenceDate()));
    }

    // ---------- internos ----------

    private void relocate(UUID userId, UUID fromId, UUID toId, RecurrenceRule rule, Set<LocalDate> dates) {
        Set<LocalDate> taken = new HashSet<>(planned(userId, toId));
        if (fromId.equals(toId)) taken.removeAll(dates);
        Map<LocalDate, LocalDate> target = new HashMap<>();
        List<LocalDate> stray = new ArrayList<>();
        // Primeiro as datas que continuam na série, para ninguém ocupar o lugar delas.
        for (LocalDate date : dates) {
            if (recurrence.occursOn(rule, date) && taken.add(date)) target.put(date, date);
            else stray.add(date);
        }
        for (LocalDate date : stray) {
            LocalDate near = rule.getUntilDate() != null && date.isAfter(rule.getUntilDate()) ? null
                    : recurrence.expand(rule, date.minusDays(NEARBY_DAYS), date.plusDays(NEARBY_DAYS)).stream()
                            .filter(d -> !taken.contains(d))
                            .min(Comparator.comparingLong(d -> Math.abs(ChronoUnit.DAYS.between(date, d))))
                            .orElse(null);
            // Sem repetição por perto, o planejamento fica na data antiga, marcada como fora da série.
            LocalDate chosen = near != null ? near : date;
            taken.add(chosen);
            target.put(date, chosen);
        }
        // Calcula tudo antes de mover, para uma data não ser arrastada duas vezes.
        List<EventCostItem> itemRows = items.findByUserIdAndEventIdOrderByCreatedAtAsc(userId, fromId).stream()
                .filter(i -> i.getOccurrenceDate() != null && target.containsKey(i.getOccurrenceDate())).toList();
        List<EventReserveEntry> reserveRows = reserves.findByUserIdAndEventId(userId, fromId).stream()
                .filter(r -> r.getOccurrenceDate() != null && target.containsKey(r.getOccurrenceDate())).toList();
        itemRows.forEach(i -> i.moveTo(toId, target.get(i.getOccurrenceDate())));
        reserveRows.forEach(r -> r.moveTo(toId, target.get(r.getOccurrenceDate())));
        items.flush();
    }

    private void move(UUID userId, UUID fromId, Predicate<LocalDate> matches, UUID toId, java.util.function.UnaryOperator<LocalDate> to) {
        items.findByUserIdAndEventIdOrderByCreatedAtAsc(userId, fromId).stream().filter(i -> matches.test(i.getOccurrenceDate()))
                .toList().forEach(i -> i.moveTo(toId, to.apply(i.getOccurrenceDate())));
        reserves.findByUserIdAndEventId(userId, fromId).stream().filter(r -> matches.test(r.getOccurrenceDate()))
                .toList().forEach(r -> r.moveTo(toId, to.apply(r.getOccurrenceDate())));
        items.flush();
    }

    private void remove(UUID userId, UUID eventId, Predicate<LocalDate> matches) {
        items.deleteAll(items.findByUserIdAndEventIdOrderByCreatedAtAsc(userId, eventId).stream()
                .filter(i -> i.getOccurrenceDate() != null && matches.test(i.getOccurrenceDate())).toList());
        reserves.deleteAll(reserves.findByUserIdAndEventId(userId, eventId).stream()
                .filter(r -> r.getOccurrenceDate() != null && matches.test(r.getOccurrenceDate())).toList());
        items.flush();
    }

    private Set<LocalDate> planned(UUID userId, UUID eventId) {
        Set<LocalDate> dates = new TreeSet<>();
        items.findByUserIdAndEventIdOrderByCreatedAtAsc(userId, eventId).forEach(i -> { if (i.getOccurrenceDate() != null) dates.add(i.getOccurrenceDate()); });
        reserves.findByUserIdAndEventId(userId, eventId).forEach(r -> { if (r.getOccurrenceDate() != null) dates.add(r.getOccurrenceDate()); });
        return dates;
    }

    /** Datas planejadas ainda sem status (realizada, cancelada…). As encerradas são histórico e não se movem. */
    private Set<LocalDate> open(UUID userId, UUID eventId, Predicate<LocalDate> matches) {
        Set<LocalDate> dates = planned(userId, eventId);
        dates.removeIf(date -> !matches.test(date) || states.findByItemTypeAndItemIdAndOccurrenceDate("EVENT", eventId, date)
                .filter(s -> !"SCHEDULED".equals(s.getStatus())).isPresent());
        return dates;
    }
}
