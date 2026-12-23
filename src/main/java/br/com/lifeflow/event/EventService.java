package br.com.lifeflow.event;

import br.com.lifeflow.calendar.CalendarService;
import br.com.lifeflow.category.Category;
import br.com.lifeflow.category.CategoryRepository;
import br.com.lifeflow.common.exception.BusinessRuleException;
import br.com.lifeflow.common.exception.NotFoundException;
import br.com.lifeflow.event.dto.EventDtos.*;
import br.com.lifeflow.eventplan.EventPlanSeries;
import br.com.lifeflow.recurrence.OccurrenceState;
import br.com.lifeflow.recurrence.OccurrenceStateRepository;
import br.com.lifeflow.recurrence.RecurrenceRule;
import br.com.lifeflow.recurrence.RecurrenceService;
import br.com.lifeflow.recurrence.dto.RecurrenceDtos.RecurrenceRequest;
import br.com.lifeflow.recurrence.dto.RecurrenceDtos.Scope;
import br.com.lifeflow.tag.Tag;
import br.com.lifeflow.tag.TagRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.*;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Eventos: compromissos com horário. Conflitos de horário geram aviso, nunca bloqueio (o usuário pode manter
 * compromissos simultâneos). O status (realizado/não realizado/cancelado) é preservado por ocorrência em séries.
 */
@Service
public class EventService {

    static final String TYPE = "EVENT";

    private final EventRepository events;
    private final CategoryRepository categories;
    private final TagRepository tags;
    private final RecurrenceService recurrence;
    private final OccurrenceStateRepository states;
    private final CalendarService calendar;
    private final EventPlanSeries plans;
    private final Clock clock;

    public EventService(EventRepository events, CategoryRepository categories, TagRepository tags, RecurrenceService recurrence,
                        OccurrenceStateRepository states, CalendarService calendar,
                        EventPlanSeries plans, Clock clock) {
        this.plans = plans;
        this.events = events;
        this.categories = categories;
        this.tags = tags;
        this.recurrence = recurrence;
        this.states = states;
        this.calendar = calendar;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<EventResponse> list(UUID userId, LocalDate from, LocalDate to) {
        return events.findByUserId(userId).stream()
                .filter(e -> {
                    if (from == null && to == null) return true;
                    if (e.getRecurrenceRuleId() != null) {
                        RecurrenceRule rule = recurrence.require(userId, e.getRecurrenceRuleId());
                        return !recurrence.expand(rule, from == null ? rule.getStartDate() : from, to == null ? rule.getStartDate().plusYears(2) : to).isEmpty();
                    }
                    return (from == null || !e.getEventDate().isBefore(from)) && (to == null || !e.getEventDate().isAfter(to));
                })
                .sorted(Comparator.comparing(Event::getEventDate).thenComparing(e -> e.getStartTime() == null ? java.time.LocalTime.MIN : e.getStartTime()))
                .map(e -> toResponse(e, e.getEventDate())).toList();
    }

    @Transactional(readOnly = true)
    public EventResponse get(UUID userId, UUID id) {
        Event e = find(userId, id);
        return toResponse(e, e.getEventDate());
    }

    @Transactional
    public EventResponse create(UUID userId, EventRequest req) {
        validate(req);
        Event e = new Event(userId);
        fields(userId, e, req);
        events.saveAndFlush(e);
        if (req.recurrence() != null) {
            e.setRecurrenceRuleId(recurrence.create(userId, req.recurrence(), req.date()).getId());
            events.saveAndFlush(e);
        }
        return toResponse(e, e.getEventDate());
    }

    @Transactional
    public EventResponse update(UUID userId, UUID id, EventRequest req, Scope scope, LocalDate occurrence) {
        Event e = find(userId, id);
        validate(req);
        if (e.getRecurrenceRuleId() == null) {
            fields(userId, e, req);
            if (req.recurrence() != null) {
                RecurrenceRule created = recurrence.create(userId, req.recurrence(), req.date());
                e.setRecurrenceRuleId(created.getId());
                plans.becameSeries(userId, id, created, req.date());
            }
            events.saveAndFlush(e);
            return toResponse(e, e.getEventDate());
        }
        RecurrenceRule rule = recurrence.require(userId, e.getRecurrenceRuleId());
        Scope sc = scope == null ? Scope.ALL : scope;
        if (sc != Scope.ALL) assertOccurrence(rule, occurrence);
        if (sc == Scope.THIS_AND_FOLLOWING && recurrence.isFirst(rule, occurrence)) sc = Scope.ALL;
        switch (sc) {
            case ALL -> {
                fields(userId, e, req);
                if (req.recurrence() != null) recurrence.apply(rule, req.recurrence(), req.date());
                else if (!req.date().equals(rule.getStartDate())) {
                    if (rule.getUntilDate() != null && rule.getUntilDate().isBefore(req.date())) {
                        throw new BusinessRuleException("A nova data inicial é posterior ao fim da série.", "date");
                    }
                    rule.setStartDate(req.date());
                }
                events.saveAndFlush(e);
                plans.ruleChanged(userId, id, rule);
                return toResponse(e, e.getEventDate());
            }
            case THIS -> {
                recurrence.skip(rule, occurrence);
                Event single = new Event(userId);
                fields(userId, single, noRecurrence(req));
                states.findByItemTypeAndItemIdAndOccurrenceDate(TYPE, id, occurrence).ifPresent(state -> {
                    single.setStatus(EventStatus.valueOf(state.getStatus()));
                    states.delete(state);
                });
                events.saveAndFlush(single);
                plans.detached(userId, id, occurrence, single.getId());
                return toResponse(single, single.getEventDate());
            }
            default -> {
                RecurrenceRule next = recurrence.copy(userId, rule, req.date());
                if (req.recurrence() != null) recurrence.apply(next, req.recurrence(), req.date());
                UnaryOperator<LocalDate> moved = recurrence.shift(rule, occurrence, req.date());
                recurrence.endBefore(rule, occurrence);
                Event following = new Event(userId);
                fields(userId, following, noRecurrence(req));
                following.setRecurrenceRuleId(next.getId());
                events.saveAndFlush(following);
                recurrence.moveMarks(TYPE, id, following.getId(), rule, next, date -> !date.isBefore(occurrence), moved);
                plans.split(userId, id, occurrence, following.getId(), next);
                return toResponse(following, following.getEventDate());
            }
        }
    }

    /** Arrastar/redimensionar blocos no calendário. */
    @Transactional
    public EventResponse reschedule(UUID userId, UUID id, EventSchedulePatch patch, Scope scope, LocalDate occurrence) {
        Event e = find(userId, id);
        boolean allDay = patch.allDay() != null ? patch.allDay() : e.isAllDay();
        LocalDate date = patch.date() != null ? patch.date() : (occurrence != null ? occurrence : e.getEventDate());
        RecurrenceRequest moved = null;
        if (e.getRecurrenceRuleId() != null && scope != Scope.THIS && occurrence != null) {
            RecurrenceRule rule = recurrence.require(userId, e.getRecurrenceRuleId());
            assertOccurrence(rule, occurrence);
            if (!date.equals(occurrence)) moved = recurrence.shifted(rule, occurrence, date);
            // Na série inteira quem anda é o início: levá-lo até a data arrastada apagaria as datas anteriores.
            if (scope != Scope.THIS_AND_FOLLOWING || recurrence.isFirst(rule, occurrence)) {
                LocalDate start = recurrence.shiftedStart(rule, occurrence, date);
                if (moved != null) recurrence.moveMarks(TYPE, id, id, rule, rule, any -> true, recurrence.shift(rule, occurrence, date));
                date = start;
                scope = Scope.ALL;
            }
        }
        EventRequest req = new EventRequest(e.getTitle(), e.getDescription(), date,
                allDay ? null : (patch.startTime() != null ? patch.startTime() : e.getStartTime()),
                allDay ? null : (patch.endTime() != null ? patch.endTime() : e.getEndTime()),
                allDay, e.getLocation(), e.getCategoryId(), e.getNotes(), new HashSet<>(e.getTagIds()), moved);
        return update(userId, id, req, scope, occurrence);
    }

    @Transactional
    public void delete(UUID userId, UUID id, Scope scope, LocalDate occurrence) {
        Event e = find(userId, id);
        if (e.getRecurrenceRuleId() == null) {
            events.delete(e);
            return;
        }
        RecurrenceRule rule = recurrence.require(userId, e.getRecurrenceRuleId());
        Scope sc = scope == null ? Scope.ALL : scope;
        LocalDate today = LocalDate.now(clock);
        switch (sc) {
            case THIS -> { assertOccurrence(rule, occurrence); recurrence.skip(rule, occurrence); plans.removed(userId, id, occurrence); }
            case THIS_AND_FOLLOWING -> {
                assertOccurrence(rule, occurrence);
                if (recurrence.isFirst(rule, occurrence)) hardDelete(userId, e);
                else { recurrence.endBefore(rule, occurrence); plans.removedFrom(userId, id, occurrence); }
            }
            default -> {
                if (!rule.getStartDate().isBefore(today)) hardDelete(userId, e);
                else { recurrence.endBefore(rule, today); plans.removedFrom(userId, id, today); }
            }
        }
    }

    private void hardDelete(UUID userId, Event e) {
        states.deleteByItemTypeAndItemId(TYPE, e.getId());
        UUID ruleId = e.getRecurrenceRuleId();
        events.delete(e);
        events.flush();
        if (ruleId != null) recurrence.delete(recurrence.require(userId, ruleId));
    }

    @Transactional
    public EventResponse duplicate(UUID userId, UUID id) {
        Event src = find(userId, id);
        Event copy = new Event(userId);
        copy.fill(src.getTitle() + " (cópia)", src.getDescription(), src.getEventDate(), src.getStartTime(), src.getEndTime(), src.isAllDay(),
                src.getLocation(), src.getCategoryId(), src.getNotes());
        copy.setTags(src.getTagIds());
        if (src.getRecurrenceRuleId() != null) copy.setRecurrenceRuleId(recurrence.copy(userId, recurrence.require(userId, src.getRecurrenceRuleId()), src.getEventDate()).getId());
        events.saveAndFlush(copy);
        return toResponse(copy, copy.getEventDate());
    }

    /** Realizado / não realizado / cancelado. Em séries, vale só para a ocorrência informada. */
    @Transactional
    public EventResponse changeStatus(UUID userId, UUID id, EventStatus status, LocalDate occurrence) {
        Event e = find(userId, id);
        if (e.getRecurrenceRuleId() == null) {
            e.setStatus(status);
            events.saveAndFlush(e);
        } else {
            assertOccurrence(recurrence.require(userId, e.getRecurrenceRuleId()), occurrence);
            OccurrenceState state = states.findByItemTypeAndItemIdAndOccurrenceDate(TYPE, id, occurrence)
                    .orElseGet(() -> new OccurrenceState(userId, TYPE, id, occurrence, status.name(), null));
            state.change(status.name(), status == EventStatus.DONE ? Instant.now(clock) : null);
            states.saveAndFlush(state);
        }
        return toResponse(e, occurrence != null ? occurrence : e.getEventDate());
    }

    // ---------- compromissos vindos de fora (Google Agenda) ----------
    // Sem as regras de categoria e etiqueta da tela: o que já está no compromisso é preservado como está.

    @Transactional
    public UUID createExternal(UUID userId, ExternalEvent from, String notes) {
        Event e = new Event(userId);
        e.fill(from.title(), from.description(), from.date(), from.startTime(), from.endTime(), from.allDay(), from.location(), null, notes);
        return events.saveAndFlush(e).getId();
    }

    /**
     * Grava a versão de fora. Em uma série, a data alterada vira um evento avulso (como "somente esta").
     * Devolve o id do compromisso que passou a representar essa data.
     */
    @Transactional
    public UUID updateExternal(UUID userId, UUID id, LocalDate occurrence, ExternalEvent from) {
        Event e = find(userId, id);
        Event target = e;
        if (e.getRecurrenceRuleId() != null) {
            RecurrenceRule rule = recurrence.require(userId, e.getRecurrenceRuleId());
            assertOccurrence(rule, occurrence);
            recurrence.skip(rule, occurrence);
            target = new Event(userId);
            target.setTags(e.getTagIds());
        }
        target.fill(from.title(), from.description(), from.date(), from.startTime(), from.endTime(), from.allDay(), from.location(),
                e.getCategoryId(), e.getNotes());
        events.saveAndFlush(target);
        if (target != e) {
            Event single = target;
            states.findByItemTypeAndItemIdAndOccurrenceDate(TYPE, id, occurrence).ifPresent(state -> {
                single.setStatus(EventStatus.valueOf(state.getStatus()));
                states.delete(state);
            });
            events.saveAndFlush(single);
            plans.detached(userId, id, occurrence, single.getId());
        }
        return target.getId();
    }

    /** Apaga o que foi apagado fora. Quem tem custos planejados fica (devolve false): apagar levaria o planejamento junto. */
    @Transactional
    public boolean removeExternal(UUID userId, UUID id, LocalDate occurrence) {
        Event e = find(userId, id);
        if (plans.hasPlan(userId, id, e.getRecurrenceRuleId() == null ? null : occurrence)) return false;
        delete(userId, id, e.getRecurrenceRuleId() == null ? null : Scope.THIS, occurrence);
        return true;
    }

    // ---------- internos ----------

    private void assertOccurrence(RecurrenceRule rule, LocalDate occurrence) {
        if (occurrence == null) throw new BusinessRuleException("Informe a ocorrência (occurrenceDate) da série.", "occurrenceDate");
        if (!recurrence.occursOn(rule, occurrence)) throw new BusinessRuleException("A ocorrência informada não existe nesta série.", "occurrenceDate");
    }

    private static EventRequest noRecurrence(EventRequest r) {
        return new EventRequest(r.title(), r.description(), r.date(), r.startTime(), r.endTime(), r.allDay(), r.location(), r.categoryId(), r.notes(), r.tagIds(), null);
    }

    private void validate(EventRequest req) {
        if (!req.allDay()) {
            if (req.startTime() == null || req.endTime() == null) throw new BusinessRuleException("Informe o horário inicial e final, ou marque dia inteiro.", "startTime");
            if (!req.endTime().isAfter(req.startTime())) throw new BusinessRuleException("O horário final deve ser depois do inicial.", "endTime");
        }
    }

    private void fields(UUID userId, Event e, EventRequest req) {
        e.fill(req.title().trim(), blank(req.description()), req.date(), req.startTime(), req.endTime(), req.allDay(), blank(req.location()),
                validCategory(userId, req.categoryId()), blank(req.notes()));
        e.setTags(validTags(userId, req.tagIds()));
    }

    private UUID validCategory(UUID userId, UUID id) {
        if (id == null) return null;
        Category c = categories.findByIdAndUserId(id, userId).orElseThrow(() -> new NotFoundException("Categoria não encontrada."));
        if (!c.isActive()) throw new BusinessRuleException("A categoria está inativa.", "categoryId");
        return c.getId();
    }

    private Set<UUID> validTags(UUID userId, Set<UUID> ids) {
        if (ids == null || ids.isEmpty()) return Set.of();
        Set<UUID> valid = tags.findAllById(ids).stream().filter(t -> t.getUserId().equals(userId)).map(Tag::getId).collect(Collectors.toSet());
        if (valid.size() != ids.size()) throw new NotFoundException("Etiqueta não encontrada.");
        return valid;
    }

    private Event find(UUID userId, UUID id) {
        return events.findByIdAndUserId(id, userId).orElseThrow(() -> new NotFoundException("Evento não encontrado."));
    }

    private EventResponse toResponse(Event e, LocalDate day) {
        boolean recurring = e.getRecurrenceRuleId() != null;
        String key = CalendarService.itemKey("EVENT", e.getId(), recurring ? day : null);
        boolean conflict = calendar.conflictingKeys(e.getUserId(), day).contains(key);
        var rule = recurring ? recurrence.toResponse(recurrence.require(e.getUserId(), e.getRecurrenceRuleId())) : null;
        return new EventResponse(e.getId(), e.getTitle(), e.getDescription(), e.getEventDate(), e.getStartTime(), e.getEndTime(), e.isAllDay(),
                e.getLocation(), e.getCategoryId(), e.getStatus(), e.getNotes(), Set.copyOf(e.getTagIds()), rule, conflict);
    }

    private static String blank(String v) {
        return v == null || v.isBlank() ? null : v.trim();
    }
}
