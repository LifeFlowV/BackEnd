package br.com.lifeflow.calendar;

import br.com.lifeflow.calendar.domain.ConflictDetector;
import br.com.lifeflow.calendar.dto.CalendarItem;
import br.com.lifeflow.card.CardService;
import br.com.lifeflow.card.domain.InvoiceStatus;
import br.com.lifeflow.category.CategoryRepository;
import br.com.lifeflow.debt.DebtService;
import br.com.lifeflow.debt.domain.InstallmentStatus;
import br.com.lifeflow.event.Event;
import br.com.lifeflow.event.EventRepository;
import br.com.lifeflow.event.EventStatus;
import br.com.lifeflow.goal.SavingsGoal;
import br.com.lifeflow.goal.SavingsGoalEntry;
import br.com.lifeflow.goal.SavingsGoalEntryRepository;
import br.com.lifeflow.goal.SavingsGoalRepository;
import br.com.lifeflow.recurrence.OccurrenceState;
import br.com.lifeflow.recurrence.OccurrenceStateRepository;
import br.com.lifeflow.recurrence.RecurrenceService;
import br.com.lifeflow.recurring.RecurringService;
import br.com.lifeflow.task.Task;
import br.com.lifeflow.task.TaskRepository;
import br.com.lifeflow.task.TaskStatus;
import br.com.lifeflow.transaction.FinancialTransaction;
import br.com.lifeflow.transaction.FinancialTransactionRepository;
import br.com.lifeflow.transaction.TransactionStatus;
import br.com.lifeflow.transaction.TransactionType;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Agregação por consulta (ADR-016): lê os módulos de origem e monta os itens. Nada é copiado para uma tabela própria,
 * então marcar algo como concluído/pago em qualquer tela reflete aqui sem duplicar registros.
 */
@Service
public class CalendarService {

    public static final Set<String> ALL_TYPES = Set.of("TASK", "EVENT", "BILL", "RECURRING_BILL", "DEBT_INSTALLMENT", "INVOICE_DUE", "GOAL");

    private final TaskRepository tasks;
    private final EventRepository events;
    private final RecurrenceService recurrence;
    private final OccurrenceStateRepository states;
    private final FinancialTransactionRepository txs;
    private final RecurringService recurring;
    private final DebtService debts;
    private final CardService cards;
    private final CategoryRepository categories;
    private final SavingsGoalRepository goals;
    private final SavingsGoalEntryRepository goalEntries;
    private final Clock clock;

    public CalendarService(TaskRepository tasks, EventRepository events, RecurrenceService recurrence, OccurrenceStateRepository states,
                           FinancialTransactionRepository txs, RecurringService recurring, DebtService debts, CardService cards,
                           CategoryRepository categories, SavingsGoalRepository goals, SavingsGoalEntryRepository goalEntries,
                           Clock clock) {
        this.tasks = tasks;
        this.events = events;
        this.recurrence = recurrence;
        this.states = states;
        this.txs = txs;
        this.recurring = recurring;
        this.debts = debts;
        this.cards = cards;
        this.categories = categories;
        this.goals = goals;
        this.goalEntries = goalEntries;
        this.clock = clock;
    }

    public static String itemKey(String type, UUID id, LocalDate occurrence) {
        return occurrence == null ? type + ":" + id : type + ":" + id + ":" + occurrence;
    }

    @Transactional(readOnly = true)
    public List<CalendarItem> items(UUID userId, LocalDate from, LocalDate to, Set<String> types, UUID categoryId, String status) {
        LocalDate today = LocalDate.now(clock);
        List<CalendarItem> all = new ArrayList<>();
        all.addAll(taskItems(userId, from, to, today));
        all.addAll(eventItems(userId, from, to));
        if (types == null || types.stream().anyMatch(t -> !t.equals("TASK") && !t.equals("EVENT") && !t.equals("GOAL"))) {
            all.addAll(financialItems(userId, from, to, today));
        }
        if (types == null || types.isEmpty() || types.contains("GOAL")) all.addAll(goalItems(userId, from, to, today));

        Set<String> conflicts = ConflictDetector.conflictingIds(all.stream()
                .filter(i -> (i.type().equals("TASK") || i.type().equals("EVENT")) && !i.allDay() && i.startTime() != null && i.endTime() != null)
                .map(i -> new ConflictDetector.Slot(i.id(), i.date(), i.startTime(), i.endTime())).toList());

        Set<UUID> categoryIds = categoryId == null ? null : expand(userId, categoryId);
        return all.stream()
                .filter(i -> types == null || types.isEmpty() || types.contains(i.type()))
                .filter(i -> categoryIds == null || (i.categoryId() != null && categoryIds.contains(i.categoryId())))
                .filter(i -> status == null || status.isBlank() || status.equalsIgnoreCase(i.status()))
                .map(i -> conflicts.contains(i.id()) ? withConflict(i) : i)
                .sorted(Comparator.comparing(CalendarItem::date).thenComparing(i -> i.startTime() == null ? java.time.LocalTime.MIN : i.startTime()).thenComparing(CalendarItem::title))
                .toList();
    }

    /** Chaves dos itens (tarefas/eventos) com horário sobreposto em um dia. */
    @Transactional(readOnly = true)
    public Set<String> conflictingKeys(UUID userId, LocalDate day) {
        return items(userId, day, day, Set.of("TASK", "EVENT"), null, null).stream().filter(CalendarItem::conflict).map(CalendarItem::id).collect(Collectors.toSet());
    }

    // ---------- tarefas e eventos ----------

    private List<CalendarItem> taskItems(UUID userId, LocalDate from, LocalDate to, LocalDate today) {
        Map<String, OccurrenceState> st = stateMap(userId, "TASK", from, to);
        List<CalendarItem> out = new ArrayList<>();
        for (Task t : tasks.findByUserIdAndParentTaskIdIsNull(userId)) {
            if (t.getRecurrenceRuleId() == null) {
                LocalDate d = t.getTaskDate();
                if (d != null && !d.isBefore(from) && !d.isAfter(to)) out.add(task(t, d, null, t.getStatus().name(), today));
            } else {
                for (LocalDate d : recurrence.expand(recurrence.require(userId, t.getRecurrenceRuleId()), from, to)) {
                    OccurrenceState s = st.get(t.getId() + "|" + d);
                    out.add(task(t, d, d, s == null ? TaskStatus.PENDING.name() : s.getStatus(), today));
                }
            }
        }
        return out;
    }

    private CalendarItem task(Task t, LocalDate date, LocalDate occurrence, String status, LocalDate today) {
        boolean done = TaskStatus.DONE.name().equals(status);
        boolean open = TaskStatus.PENDING.name().equals(status) || TaskStatus.IN_PROGRESS.name().equals(status);
        return new CalendarItem(itemKey("TASK", t.getId(), occurrence), "TASK", t.getId(), t.getTitle(), date, t.getStartTime(), t.getEndTime(),
                t.getStartTime() == null, status, done, null, null, occurrence != null, occurrence, false, t.getPriority().name(), null,
                open && date.isBefore(today), t.getCategoryId(), true);
    }

    private List<CalendarItem> eventItems(UUID userId, LocalDate from, LocalDate to) {
        Map<String, OccurrenceState> st = stateMap(userId, "EVENT", from, to);
        List<CalendarItem> out = new ArrayList<>();
        for (Event e : events.findByUserId(userId)) {
            if (e.getRecurrenceRuleId() == null) {
                if (!e.getEventDate().isBefore(from) && !e.getEventDate().isAfter(to)) out.add(event(e, e.getEventDate(), null, e.getStatus().name()));
            } else {
                for (LocalDate d : recurrence.expand(recurrence.require(userId, e.getRecurrenceRuleId()), from, to)) {
                    OccurrenceState s = st.get(e.getId() + "|" + d);
                    out.add(event(e, d, d, s == null ? EventStatus.SCHEDULED.name() : s.getStatus()));
                }
            }
        }
        return out;
    }

    private CalendarItem event(Event e, LocalDate date, LocalDate occurrence, String status) {
        return new CalendarItem(itemKey("EVENT", e.getId(), occurrence), "EVENT", e.getId(), e.getTitle(), date, e.getStartTime(), e.getEndTime(),
                e.isAllDay(), status, EventStatus.DONE.name().equals(status), null, null, occurrence != null, occurrence, false, null,
                e.getLocation(), false, e.getCategoryId(), true);
    }

    private Map<String, OccurrenceState> stateMap(UUID userId, String type, LocalDate from, LocalDate to) {
        return states.findByUserIdAndItemTypeAndOccurrenceDateBetween(userId, type, from, to).stream()
                .collect(Collectors.toMap(s -> s.getItemId() + "|" + s.getOccurrenceDate(), Function.identity(), (a, b) -> a));
    }

    // ---------- itens financeiros (vinculados aos registros reais) ----------

    private List<CalendarItem> financialItems(UUID userId, LocalDate from, LocalDate to, LocalDate today) {
        List<CalendarItem> out = new ArrayList<>();

        for (FinancialTransaction t : txs.findByUserIdAndStatusAndDueDateBetween(userId, TransactionStatus.PLANNED, from, to)) {
            if (t.getType() != TransactionType.INCOME && t.getType() != TransactionType.EXPENSE) continue;
            out.add(new CalendarItem(itemKey("BILL", t.getId(), null), "BILL", t.getId(), t.getDescription(), t.getDueDate(), null, null, true,
                    "PLANNED", false, t.getAmount(), t.getType() == TransactionType.INCOME ? "IN" : "OUT", false, null, false, null, null,
                    t.getDueDate().isBefore(today), t.getCategoryId(), false));
        }

        recurring.occurrences(userId, from, to).forEach(o -> out.add(new CalendarItem(itemKey("RECURRING_BILL", o.templateId(), o.date()),
                "RECURRING_BILL", o.templateId(), o.description(), o.date(), null, null, true, o.settled() ? "SETTLED" : "PLANNED", o.settled(),
                o.amount(), o.type() == TransactionType.INCOME ? "IN" : "OUT", true, o.date(), false, null, null, !o.settled() && o.date().isBefore(today),
                o.categoryId(), false)));

        debts.installmentsBetween(userId, from, to).forEach(i -> out.add(new CalendarItem(itemKey("DEBT_INSTALLMENT", i.id(), null),
                "DEBT_INSTALLMENT", i.id(), "Dívida " + i.debtName() + " — parcela " + i.number() + "/" + i.count(), i.dueDate(), null, null, true,
                i.status().name(), i.status() == InstallmentStatus.PAID, i.remaining().signum() > 0 ? i.remaining() : i.totalDue(), "OUT", false, null,
                false, null, i.creditor(), i.status() == InstallmentStatus.OVERDUE, null, false)));

        cards.listInvoices(userId, null, from, to).forEach(i -> out.add(new CalendarItem(itemKey("INVOICE_DUE", i.id(), null),
                "INVOICE_DUE", i.id(), "Fatura " + i.cardName(), i.dueDate(), null, null, true, i.status().name(), i.status() == InvoiceStatus.PAID,
                i.status() == InvoiceStatus.PAID ? i.total() : i.remaining(), "OUT", false, null, false, null, null, i.status() == InvoiceStatus.OVERDUE,
                null, false)));
        return out;
    }

    // ---------- metas de economia ----------

    /** A meta aparece no dia do prazo. Não é conta a pagar: fica fora dos totais (sem direção) e dos lembretes. */
    private List<CalendarItem> goalItems(UUID userId, LocalDate from, LocalDate to, LocalDate today) {
        List<SavingsGoal> due = goals.findByUserIdAndTargetDateBetween(userId, from, to);
        if (due.isEmpty()) return List.of();
        Map<UUID, BigDecimal> saved = goalEntries.findByUserIdOrderByEntryDateAscCreatedAtAsc(userId).stream()
                .collect(Collectors.toMap(SavingsGoalEntry::getGoalId, SavingsGoalEntry::getAmount, BigDecimal::add));
        return due.stream().map(g -> {
            boolean reached = saved.getOrDefault(g.getId(), BigDecimal.ZERO).compareTo(g.getTargetAmount()) >= 0;
            return new CalendarItem(itemKey("GOAL", g.getId(), null), "GOAL", g.getId(), "Meta: " + g.getName(), g.getTargetDate(), null, null, true,
                    reached ? "DONE" : "PLANNED", reached, g.getTargetAmount(), null, false, null, false, null, null,
                    !reached && g.getTargetDate().isBefore(today), null, false);
        }).toList();
    }

    private Set<UUID> expand(UUID userId, UUID categoryId) {
        Set<UUID> ids = new HashSet<>(Set.of(categoryId));
        categories.findByUserIdAndParentId(userId, categoryId).forEach(c -> ids.add(c.getId()));
        return ids;
    }

    private static CalendarItem withConflict(CalendarItem i) {
        return new CalendarItem(i.id(), i.type(), i.sourceId(), i.title(), i.date(), i.startTime(), i.endTime(), i.allDay(), i.status(), i.done(),
                i.amount(), i.direction(), i.recurring(), i.occurrenceDate(), true, i.priority(), i.location(), i.overdue(), i.categoryId(), i.editable());
    }
}
