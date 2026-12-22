package br.com.lifeflow.task;

import br.com.lifeflow.category.Category;
import br.com.lifeflow.category.CategoryRepository;
import br.com.lifeflow.common.exception.BusinessRuleException;
import br.com.lifeflow.common.exception.NotFoundException;
import br.com.lifeflow.recurrence.OccurrenceState;
import br.com.lifeflow.recurrence.OccurrenceStateRepository;
import br.com.lifeflow.recurrence.RecurrenceRule;
import br.com.lifeflow.recurrence.RecurrenceService;
import br.com.lifeflow.recurrence.dto.RecurrenceDtos.RecurrenceRequest;
import br.com.lifeflow.recurrence.dto.RecurrenceDtos.Scope;
import br.com.lifeflow.tag.Tag;
import br.com.lifeflow.tag.TagRepository;
import br.com.lifeflow.task.dto.TaskDtos.*;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.*;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Tarefas e subtarefas (2 níveis). Atraso é derivado. Em séries recorrentes, a edição/exclusão escolhe o escopo
 * (esta / esta e as próximas / toda a série) e a conclusão é registrada por ocorrência, preservando o histórico.
 */
@Service
public class TaskService {

    static final String TYPE = "TASK";

    private final TaskRepository tasks;
    private final CategoryRepository categories;
    private final TagRepository tags;
    private final RecurrenceService recurrence;
    private final OccurrenceStateRepository states;
    private final Clock clock;

    public TaskService(TaskRepository tasks, CategoryRepository categories, TagRepository tags, RecurrenceService recurrence,
                       OccurrenceStateRepository states, Clock clock) {
        this.tasks = tasks;
        this.categories = categories;
        this.tags = tags;
        this.recurrence = recurrence;
        this.states = states;
        this.clock = clock;
    }

    // ---------- consulta ----------

    public record Filter(LocalDate from, LocalDate to, TaskStatus status, TaskPriority priority, UUID categoryId, UUID tagId, String q) { }

    @Transactional(readOnly = true)
    public List<TaskResponse> list(UUID userId, Filter f) {
        List<Task> top = tasks.findByUserIdAndParentTaskIdIsNull(userId);
        Map<UUID, List<Task>> children = childrenOf(userId, top);
        Set<UUID> categoryIds = f.categoryId() == null ? null : expandCategory(userId, f.categoryId());
        String q = f.q() == null ? null : f.q().trim().toLowerCase(Locale.ROOT);
        return top.stream()
                .filter(t -> f.status() == null || t.getStatus() == f.status())
                .filter(t -> f.priority() == null || t.getPriority() == f.priority())
                .filter(t -> categoryIds == null || (t.getCategoryId() != null && categoryIds.contains(t.getCategoryId())))
                .filter(t -> f.tagId() == null || t.getTagIds().contains(f.tagId()))
                .filter(t -> q == null || q.isEmpty() || t.getTitle().toLowerCase(Locale.ROOT).contains(q))
                .filter(t -> inRange(t, f.from(), f.to()))
                .sorted(Comparator.comparing((Task t) -> t.getTaskDate() == null ? LocalDate.MAX : t.getTaskDate()).thenComparing(Task::getTitle, String.CASE_INSENSITIVE_ORDER))
                .map(t -> toResponse(t, children.getOrDefault(t.getId(), List.of()))).toList();
    }

    private boolean inRange(Task t, LocalDate from, LocalDate to) {
        if (from == null && to == null) return true;
        if (t.getRecurrenceRuleId() != null) {
            RecurrenceRule rule = recurrence.require(t.getUserId(), t.getRecurrenceRuleId());
            return !recurrence.expand(rule, from == null ? rule.getStartDate() : from, to == null ? rule.getStartDate().plusYears(2) : to).isEmpty();
        }
        if (t.getTaskDate() == null) return false;
        return (from == null || !t.getTaskDate().isBefore(from)) && (to == null || !t.getTaskDate().isAfter(to));
    }

    @Transactional(readOnly = true)
    public TaskResponse get(UUID userId, UUID id) {
        Task task = find(userId, id);
        return toResponse(task, tasks.findByUserIdAndParentTaskId(userId, id));
    }

    @Transactional(readOnly = true)
    public List<HistoryEntry> history(UUID userId, LocalDate from, LocalDate to) {
        Instant start = from.atStartOfDay(clock.getZone()).toInstant();
        Instant end = to.plusDays(1).atStartOfDay(clock.getZone()).toInstant();
        List<HistoryEntry> out = new ArrayList<>();
        tasks.findByUserIdAndStatusAndCompletedAtBetween(userId, TaskStatus.DONE, start, end)
                .forEach(t -> out.add(new HistoryEntry(t.getId(), t.getTitle(), t.getCompletedAt(), t.getTaskDate())));
        Map<UUID, Task> byId = new HashMap<>();
        states.findByUserIdAndItemTypeAndStatusAndCompletedAtBetween(userId, TYPE, TaskStatus.DONE.name(), start, end).forEach(s -> {
            Task t = byId.computeIfAbsent(s.getItemId(), k -> tasks.findByIdAndUserId(k, userId).orElse(null));
            if (t != null) out.add(new HistoryEntry(t.getId(), t.getTitle(), s.getCompletedAt(), s.getOccurrenceDate()));
        });
        out.sort(Comparator.comparing(HistoryEntry::completedAt).reversed());
        return out;
    }

    // ---------- criação / edição ----------

    @Transactional
    public TaskResponse create(UUID userId, TaskRequest req) {
        validate(req, req.parentTaskId() != null);
        if (req.parentTaskId() != null) {
            Task parent = find(userId, req.parentTaskId());
            if (parent.getParentTaskId() != null) throw new BusinessRuleException("Subtarefas não podem ter outras subtarefas.", "parentTaskId");
            if (parent.getRecurrenceRuleId() != null) throw new BusinessRuleException("Tarefas recorrentes não aceitam subtarefas.", "parentTaskId");
        }
        Task task = new Task(userId, req.parentTaskId());
        fields(userId, task, req);
        if (req.status() != null) task.changeStatus(req.status(), Instant.now(clock));
        tasks.saveAndFlush(task);
        if (req.recurrence() != null) {
            task.setRecurrenceRuleId(recurrence.create(userId, req.recurrence(), req.date()).getId());
            tasks.saveAndFlush(task);
        }
        return get(userId, task.getId());
    }

    @Transactional
    public TaskResponse update(UUID userId, UUID id, TaskRequest req, Scope scope, LocalDate occurrence) {
        Task task = find(userId, id);
        validate(req, task.getParentTaskId() != null);
        if (task.getRecurrenceRuleId() == null) {
            fields(userId, task, req);
            if (req.status() != null && req.status() != task.getStatus()) task.changeStatus(req.status(), Instant.now(clock));
            if (req.recurrence() != null && task.getParentTaskId() == null) {
                task.setRecurrenceRuleId(recurrence.create(userId, req.recurrence(), req.date()).getId());
            }
            tasks.saveAndFlush(task);
            return get(userId, id);
        }

        RecurrenceRule rule = recurrence.require(userId, task.getRecurrenceRuleId());
        Scope sc = scope == null ? Scope.ALL : scope;
        if (sc != Scope.ALL) assertOccurrence(rule, occurrence);
        if (sc == Scope.THIS_AND_FOLLOWING && recurrence.isFirst(rule, occurrence)) sc = Scope.ALL;
        switch (sc) {
            case ALL -> {
                LocalDate newStart = req.date() != null ? req.date() : rule.getStartDate();
                fields(userId, task, req);
                task.setTaskDate(newStart);
                if (req.recurrence() != null) recurrence.apply(rule, req.recurrence(), newStart);
                else if (!newStart.equals(rule.getStartDate())) {
                    if (rule.getUntilDate() != null && rule.getUntilDate().isBefore(newStart)) {
                        throw new BusinessRuleException("A nova data inicial é posterior ao fim da série.", "date");
                    }
                    rule.setStartDate(newStart);
                }
                tasks.saveAndFlush(task);
                return get(userId, id);
            }
            case THIS -> {
                recurrence.skip(rule, occurrence);
                Task single = new Task(userId, null);
                fields(userId, single, withDate(req, req.date() != null ? req.date() : occurrence));
                Optional<OccurrenceState> marked = states.findByItemTypeAndItemIdAndOccurrenceDate(TYPE, id, occurrence);
                if (req.status() != null) single.changeStatus(req.status(), Instant.now(clock));
                else marked.ifPresent(state -> single.changeStatus(TaskStatus.valueOf(state.getStatus()),
                        state.getCompletedAt() != null ? state.getCompletedAt() : Instant.now(clock)));
                marked.ifPresent(states::delete);
                tasks.saveAndFlush(single);
                return get(userId, single.getId());
            }
            default -> {
                LocalDate newStart = req.date() != null ? req.date() : occurrence;
                RecurrenceRule next = recurrence.copy(userId, rule, newStart);
                if (req.recurrence() != null) recurrence.apply(next, req.recurrence(), newStart);
                UnaryOperator<LocalDate> moved = recurrence.shift(rule, occurrence, newStart);
                recurrence.endBefore(rule, occurrence);
                Task following = new Task(userId, null);
                fields(userId, following, withDate(req, newStart));
                following.setRecurrenceRuleId(next.getId());
                tasks.saveAndFlush(following);
                recurrence.moveMarks(TYPE, id, following.getId(), rule, next, date -> !date.isBefore(occurrence), moved);
                return get(userId, following.getId());
            }
        }
    }

    /** Arrastar/redimensionar no calendário: muda só a agenda, respeitando o escopo em séries. */
    @Transactional
    public TaskResponse reschedule(UUID userId, UUID id, SchedulePatch patch, Scope scope, LocalDate occurrence) {
        Task t = find(userId, id);
        LocalDate date = patch.date();
        RecurrenceRequest moved = null;
        if (t.getRecurrenceRuleId() != null && scope != Scope.THIS && occurrence != null && date != null) {
            RecurrenceRule rule = recurrence.require(userId, t.getRecurrenceRuleId());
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
        TaskRequest req = new TaskRequest(t.getTitle(), t.getDescription(), date, patch.startTime(), patch.endTime(), t.getPriority(),
                null, t.getCategoryId(), t.getNotes(), new HashSet<>(t.getTagIds()), t.getParentTaskId(), moved);
        return update(userId, id, req, scope, occurrence);
    }

    @Transactional
    public void delete(UUID userId, UUID id, Scope scope, LocalDate occurrence) {
        Task task = find(userId, id);
        if (task.getRecurrenceRuleId() == null) {
            hardDelete(userId, task);
            return;
        }
        RecurrenceRule rule = recurrence.require(userId, task.getRecurrenceRuleId());
        Scope sc = scope == null ? Scope.ALL : scope;
        LocalDate today = LocalDate.now(clock);
        switch (sc) {
            case THIS -> { assertOccurrence(rule, occurrence); recurrence.skip(rule, occurrence); }
            case THIS_AND_FOLLOWING -> {
                assertOccurrence(rule, occurrence);
                if (recurrence.isFirst(rule, occurrence)) hardDelete(userId, task); else recurrence.endBefore(rule, occurrence);
            }
            default -> {
                // "Toda a série": o que já aconteceu fica no histórico; só o futuro deixa de existir.
                if (!rule.getStartDate().isBefore(today)) hardDelete(userId, task); else recurrence.endBefore(rule, today);
            }
        }
    }

    private void hardDelete(UUID userId, Task task) {
        tasks.deleteAll(tasks.findByUserIdAndParentTaskId(userId, task.getId()));
        states.deleteByItemTypeAndItemId(TYPE, task.getId());
        UUID ruleId = task.getRecurrenceRuleId();
        tasks.delete(task);
        tasks.flush();
        if (ruleId != null) recurrence.delete(recurrence.require(userId, ruleId));
    }

    @Transactional
    public TaskResponse duplicate(UUID userId, UUID id) {
        Task src = find(userId, id);
        if (src.getParentTaskId() != null) throw new BusinessRuleException("Duplique a tarefa principal.");
        Task copy = new Task(userId, null);
        copy.fill(src.getTitle() + " (cópia)", src.getDescription(), src.getTaskDate(), src.getStartTime(), src.getEndTime(), src.getPriority(), src.getCategoryId(), src.getNotes());
        copy.setTags(src.getTagIds());
        if (src.getRecurrenceRuleId() != null) copy.setRecurrenceRuleId(recurrence.copy(userId, recurrence.require(userId, src.getRecurrenceRuleId()), src.getTaskDate()).getId());
        tasks.saveAndFlush(copy);
        for (Task sub : tasks.findByUserIdAndParentTaskId(userId, id)) {
            Task s = new Task(userId, copy.getId());
            s.fill(sub.getTitle(), sub.getDescription(), sub.getTaskDate(), sub.getStartTime(), sub.getEndTime(), sub.getPriority(), sub.getCategoryId(), sub.getNotes());
            tasks.save(s);
        }
        tasks.flush();
        return get(userId, copy.getId());
    }

    // ---------- conclusão ----------

    /** Muda o status. Em tarefa recorrente o estado é da ocorrência informada; o modelo da série não muda. */
    @Transactional
    public TaskResponse changeStatus(UUID userId, UUID id, TaskStatus status, LocalDate occurrence) {
        Task task = find(userId, id);
        Instant now = Instant.now(clock);
        if (task.getRecurrenceRuleId() == null) {
            task.changeStatus(status, now);
            tasks.saveAndFlush(task);
        } else {
            RecurrenceRule rule = recurrence.require(userId, task.getRecurrenceRuleId());
            assertOccurrence(rule, occurrence);
            OccurrenceState state = states.findByItemTypeAndItemIdAndOccurrenceDate(TYPE, id, occurrence)
                    .orElseGet(() -> new OccurrenceState(userId, TYPE, id, occurrence, status.name(), null));
            state.change(status.name(), status == TaskStatus.DONE ? now : null);
            states.saveAndFlush(state);
        }
        return get(userId, id);
    }

    // ---------- internos ----------

    private void assertOccurrence(RecurrenceRule rule, LocalDate occurrence) {
        if (occurrence == null) throw new BusinessRuleException("Informe a ocorrência (occurrenceDate) da série.", "occurrenceDate");
        if (!recurrence.occursOn(rule, occurrence)) throw new BusinessRuleException("A ocorrência informada não existe nesta série.", "occurrenceDate");
    }

    private static TaskRequest withDate(TaskRequest r, LocalDate date) {
        return new TaskRequest(r.title(), r.description(), date, r.startTime(), r.endTime(), r.priority(), r.status(), r.categoryId(), r.notes(), r.tagIds(), null, null);
    }

    private void validate(TaskRequest req, boolean isSubtask) {
        if ((req.startTime() != null || req.endTime() != null) && req.date() == null) {
            throw new BusinessRuleException("Informe a data para usar horários.", "date");
        }
        if (req.startTime() != null && req.endTime() != null && !req.endTime().isAfter(req.startTime())) {
            throw new BusinessRuleException("O horário final deve ser depois do inicial.", "endTime");
        }
        if (req.recurrence() != null) {
            if (isSubtask) throw new BusinessRuleException("Subtarefas não podem ser recorrentes.", "recurrence");
            if (req.date() == null) throw new BusinessRuleException("Informe a data inicial para repetir a tarefa.", "date");
        }
    }

    private void fields(UUID userId, Task task, TaskRequest req) {
        task.fill(req.title().trim(), blank(req.description()), req.date(), req.startTime(), req.endTime(), req.priority(),
                validCategory(userId, req.categoryId()), blank(req.notes()));
        task.setTags(validTags(userId, req.tagIds()));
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

    private Set<UUID> expandCategory(UUID userId, UUID id) {
        Category c = categories.findByIdAndUserId(id, userId).orElseThrow(() -> new NotFoundException("Categoria não encontrada."));
        Set<UUID> ids = new HashSet<>(Set.of(c.getId()));
        categories.findByUserIdAndParentId(userId, id).forEach(k -> ids.add(k.getId()));
        return ids;
    }

    private Task find(UUID userId, UUID id) {
        return tasks.findByIdAndUserId(id, userId).orElseThrow(() -> new NotFoundException("Tarefa não encontrada."));
    }

    private Map<UUID, List<Task>> childrenOf(UUID userId, List<Task> top) {
        if (top.isEmpty()) return Map.of();
        return tasks.findByUserIdAndParentTaskIdIn(userId, top.stream().map(Task::getId).toList()).stream()
                .sorted(Comparator.comparing(Task::getCreatedAt)).collect(Collectors.groupingBy(Task::getParentTaskId));
    }

    private TaskResponse toResponse(Task t, List<Task> subs) {
        LocalDate today = LocalDate.now(clock);
        boolean overdue = t.getRecurrenceRuleId() == null && t.getTaskDate() != null && t.getTaskDate().isBefore(today)
                && (t.getStatus() == TaskStatus.PENDING || t.getStatus() == TaskStatus.IN_PROGRESS);
        RecurrenceRule rule = t.getRecurrenceRuleId() == null ? null : recurrence.require(t.getUserId(), t.getRecurrenceRuleId());
        LocalDate next = rule == null ? null : nextOpen(t, rule, today);
        List<TaskResponse> children = subs.stream().map(s -> toResponse(s, List.of())).toList();
        int done = (int) subs.stream().filter(s -> s.getStatus() == TaskStatus.DONE).count();
        return new TaskResponse(t.getId(), t.getParentTaskId(), t.getTitle(), t.getDescription(), t.getTaskDate(), t.getStartTime(), t.getEndTime(),
                t.getPriority(), t.getStatus(), t.getCategoryId(), t.getNotes(), t.getCompletedAt(), Set.copyOf(t.getTagIds()),
                rule == null ? null : recurrence.toResponse(rule), overdue, next, children, subs.size(), done);
    }

    /** A próxima data que ainda não foi concluída nem cancelada: é a que o botão de concluir da lista marca. */
    private LocalDate nextOpen(Task t, RecurrenceRule rule, LocalDate today) {
        Set<LocalDate> closed = states.findByItemTypeAndItemId(TYPE, t.getId()).stream()
                .filter(s -> TaskStatus.DONE.name().equals(s.getStatus()) || TaskStatus.CANCELED.name().equals(s.getStatus()))
                .map(OccurrenceState::getOccurrenceDate).collect(Collectors.toSet());
        return recurrence.expand(rule, today, today.plusYears(1)).stream().filter(d -> !closed.contains(d)).findFirst().orElse(null);
    }

    private static String blank(String v) {
        return v == null || v.isBlank() ? null : v.trim();
    }
}
