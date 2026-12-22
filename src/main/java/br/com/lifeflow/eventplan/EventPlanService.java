package br.com.lifeflow.eventplan;

import br.com.lifeflow.account.AccountBalanceService;
import br.com.lifeflow.account.AccountRepository;
import br.com.lifeflow.category.Category;
import br.com.lifeflow.category.CategoryRepository;
import br.com.lifeflow.category.CategoryType;
import br.com.lifeflow.common.exception.BusinessRuleException;
import br.com.lifeflow.common.exception.NotFoundException;
import br.com.lifeflow.common.money.MoneyRules;
import br.com.lifeflow.event.Event;
import br.com.lifeflow.event.EventRepository;
import br.com.lifeflow.event.EventStatus;
import br.com.lifeflow.eventplan.domain.PlanTotals;
import br.com.lifeflow.eventplan.dto.EventPlanDtos.*;
import br.com.lifeflow.transaction.FinancialTransaction;
import br.com.lifeflow.transaction.FinancialTransactionRepository;
import br.com.lifeflow.transaction.TransactionService;
import br.com.lifeflow.transaction.TransactionStatus;
import br.com.lifeflow.transaction.TransactionType;
import br.com.lifeflow.transaction.dto.TransactionRequest;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Custo estimado e reserva por evento (LF-004). A reserva é virtual: não cria lançamento nem altera saldo de conta.
 * O vínculo com o dinheiro real acontece quando um item vira despesa. Alterações travam a linha do evento, para que
 * cliques simultâneos não registrem a mesma despesa duas vezes nem deixem a reserva negativa.
 */
@Service
public class EventPlanService {

    private final EventRepository events;
    private final EventCostItemRepository items;
    private final EventReserveEntryRepository reserves;
    private final CategoryRepository categories;
    private final FinancialTransactionRepository transactions;
    private final TransactionService transactionService;
    private final AccountRepository accounts;
    private final AccountBalanceService balances;
    private final Clock clock;

    public EventPlanService(EventRepository events, EventCostItemRepository items, EventReserveEntryRepository reserves,
                            CategoryRepository categories, FinancialTransactionRepository transactions,
                            TransactionService transactionService, AccountRepository accounts, AccountBalanceService balances,
                            Clock clock) {
        this.events = events;
        this.items = items;
        this.reserves = reserves;
        this.categories = categories;
        this.transactions = transactions;
        this.transactionService = transactionService;
        this.accounts = accounts;
        this.balances = balances;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public PlanResponse get(UUID userId, UUID eventId) {
        Event event = events.findByIdAndUserId(eventId, userId).orElseThrow(EventPlanService::eventNotFound);
        return response(event);
    }

    @Transactional(readOnly = true)
    public PlansOverview overview(UUID userId) {
        Map<UUID, List<EventCostItem>> itemsByEvent = items.findByUserIdOrderByCreatedAtAsc(userId).stream()
                .collect(Collectors.groupingBy(EventCostItem::getEventId));
        Map<UUID, BigDecimal> reservedByEvent = reserves.findByUserId(userId).stream()
                .collect(Collectors.toMap(EventReserveEntry::getEventId, EventReserveEntry::getAmount, BigDecimal::add));
        Set<UUID> eventIds = new HashSet<>(itemsByEvent.keySet());
        eventIds.addAll(reservedByEvent.keySet());
        Map<UUID, FinancialTransaction> linked = linked(userId, itemsByEvent.values().stream().flatMap(List::stream).toList());

        LocalDate today = LocalDate.now(clock);
        List<PlanSummary> summaries = events.findAllById(eventIds).stream()
                .filter(e -> e.getUserId().equals(userId))
                .map(e -> {
                    long days = ChronoUnit.DAYS.between(today, e.getEventDate());
                    PlanTotals t = totals(e, itemsByEvent.getOrDefault(e.getId(), List.of()), linked,
                            reservedByEvent.getOrDefault(e.getId(), BigDecimal.ZERO), days);
                    return new PlanSummary(e.getId(), e.getTitle(), e.getEventDate(), e.getStatus(), days, t.estimated(), t.paid(),
                            t.reserved(), t.held(), t.toReserve(), t.perWeek());
                })
                // Primeiro os abertos, do mais próximo para o mais distante; depois os encerrados, do mais recente para o antigo.
                .sorted(Comparator.<PlanSummary, Boolean>comparing(s -> s.status() != EventStatus.SCHEDULED)
                        .thenComparingLong(s -> s.status() == EventStatus.SCHEDULED ? s.daysUntil() : -s.daysUntil())
                        .thenComparing(PlanSummary::title))
                .toList();

        BigDecimal balance = accounts.findByUserId(userId).stream().filter(a -> !a.isArchived()).map(balances::current)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal held = sum(summaries, PlanSummary::held);
        return new PlansOverview(balance, held, balance.subtract(held), sum(summaries, PlanSummary::toReserve), summaries);
    }

    @Transactional
    public PlanResponse addItem(UUID userId, UUID eventId, CostItemRequest req) {
        Event event = lock(userId, eventId);
        List<EventCostItem> current = items.findByUserIdAndEventIdOrderByCreatedAtAsc(userId, eventId);
        String group = group(req.optionGroup(), current, null);
        EventCostItem item = new EventCostItem(userId, eventId);
        item.fill(req.description().trim(), validCategory(userId, req.categoryId()), MoneyRules.round(req.amount()), group);
        item.setSelected(group == null || current.stream().noneMatch(i -> group.equals(i.getOptionGroup())));
        items.saveAndFlush(item);
        return response(event);
    }

    @Transactional
    public PlanResponse updateItem(UUID userId, UUID eventId, UUID itemId, CostItemRequest req) {
        Event event = lock(userId, eventId);
        EventCostItem item = item(userId, eventId, itemId);
        List<EventCostItem> current = items.findByUserIdAndEventIdOrderByCreatedAtAsc(userId, eventId);
        String oldGroup = item.getOptionGroup();
        String group = group(req.optionGroup(), current, itemId);
        if (!Objects.equals(oldGroup, group)) {
            if (activeExpense(userId, item) != null) {
                throw new BusinessRuleException("Este item já tem uma despesa registrada e não pode mudar de grupo.", "optionGroup");
            }
            item.setSelected(group == null || current.stream().noneMatch(i -> !i.getId().equals(itemId) && group.equals(i.getOptionGroup())));
        }
        // Manter a categoria atual é sempre permitido, mesmo que ela tenha sido desativada depois.
        UUID categoryId = Objects.equals(item.getCategoryId(), req.categoryId()) ? item.getCategoryId() : validCategory(userId, req.categoryId());
        item.fill(req.description().trim(), categoryId, MoneyRules.round(req.amount()), group);
        ensureChoice(current);
        items.flush();
        return response(event);
    }

    @Transactional
    public PlanResponse deleteItem(UUID userId, UUID eventId, UUID itemId) {
        Event event = lock(userId, eventId);
        EventCostItem item = item(userId, eventId, itemId);
        FinancialTransaction expense = activeExpense(userId, item);
        if (expense != null && expense.getStatus() == TransactionStatus.SETTLED) {
            throw new BusinessRuleException("Este item já foi pago. Estorne a despesa em Transações antes de excluí-lo.");
        }
        items.delete(item);
        items.flush();
        ensureChoice(items.findByUserIdAndEventIdOrderByCreatedAtAsc(userId, eventId));
        items.flush();
        return response(event);
    }

    /** Escolhe uma alternativa: as demais do grupo deixam de contar na estimativa. */
    @Transactional
    public PlanResponse select(UUID userId, UUID eventId, UUID itemId) {
        Event event = lock(userId, eventId);
        EventCostItem chosen = item(userId, eventId, itemId);
        if (chosen.getOptionGroup() != null) {
            List<EventCostItem> siblings = items.findByUserIdAndEventIdOrderByCreatedAtAsc(userId, eventId).stream()
                    .filter(i -> chosen.getOptionGroup().equals(i.getOptionGroup())).toList();
            if (siblings.stream().anyMatch(i -> !i.getId().equals(itemId) && activeExpense(userId, i) != null)) {
                throw new BusinessRuleException("Outra alternativa deste grupo já tem despesa registrada.");
            }
            siblings.forEach(i -> i.setSelected(i.getId().equals(itemId)));
            items.flush();
        }
        return response(event);
    }

    /** Transforma a estimativa em despesa real (paga) ou em conta a pagar. */
    @Transactional
    public PlanResponse registerExpense(UUID userId, UUID eventId, UUID itemId, ExpenseRequest req) {
        Event event = lock(userId, eventId);
        EventCostItem item = item(userId, eventId, itemId);
        if (!item.isSelected()) throw new BusinessRuleException("Escolha esta alternativa antes de registrar a despesa.");
        if (activeExpense(userId, item) != null) throw new BusinessRuleException("Este item já tem uma despesa registrada.");

        LocalDate date = req.date() != null ? req.date() : LocalDate.now(clock);
        BigDecimal amount = req.amount() != null ? req.amount() : item.getAmount();
        String description = cut(item.getDescription() + " · " + event.getTitle(), 120);
        var created = transactionService.create(userId, new TransactionRequest(TransactionType.EXPENSE, description, amount, date,
                req.paid() ? null : date, req.accountId(), item.getCategoryId(), null, req.paid(), req.paid() ? date : null, null, null));
        item.setTransactionId(created.id());
        items.saveAndFlush(item);
        return response(event);
    }

    @Transactional
    public PlanResponse addReserve(UUID userId, UUID eventId, ReserveRequest req) {
        Event event = lock(userId, eventId);
        assertOpen(event);
        BigDecimal amount = MoneyRules.round(req.amount());
        if (amount.signum() == 0) throw new BusinessRuleException("Informe um valor diferente de zero.", "amount");
        LocalDate today = LocalDate.now(clock);
        LocalDate date = req.date() != null ? req.date() : today;
        if (date.isAfter(today)) throw new BusinessRuleException("A data da reserva não pode ser futura.", "date");
        if (reservedTotal(userId, eventId).add(amount).signum() < 0) {
            throw new BusinessRuleException("Não é possível liberar mais do que está guardado.", "amount");
        }
        String note = req.note() == null || req.note().isBlank() ? null : req.note().trim();
        reserves.saveAndFlush(new EventReserveEntry(userId, eventId, amount, date, note));
        return response(event);
    }

    @Transactional
    public PlanResponse deleteReserve(UUID userId, UUID eventId, UUID reserveId) {
        Event event = lock(userId, eventId);
        assertOpen(event);
        EventReserveEntry entry = reserves.findByIdAndUserIdAndEventId(reserveId, userId, eventId)
                .orElseThrow(() -> new NotFoundException("Reserva não encontrada."));
        if (reservedTotal(userId, eventId).subtract(entry.getAmount()).signum() < 0) {
            throw new BusinessRuleException("Excluir esta reserva deixaria o total guardado negativo.");
        }
        reserves.delete(entry);
        reserves.flush();
        return response(event);
    }

    // ---------- internos ----------

    private PlanResponse response(Event event) {
        UUID userId = event.getUserId();
        List<EventCostItem> list = items.findByUserIdAndEventIdOrderByCreatedAtAsc(userId, event.getId());
        List<EventReserveEntry> entries = reserves.findByUserIdAndEventIdOrderByEntryDateAscCreatedAtAsc(userId, event.getId());
        Map<UUID, FinancialTransaction> linked = linked(userId, list);
        long days = ChronoUnit.DAYS.between(LocalDate.now(clock), event.getEventDate());
        BigDecimal reserved = entries.stream().map(EventReserveEntry::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        PlanTotals t = totals(event, list, linked, reserved, days);
        List<CostItemResponse> itemResponses = list.stream().map(i -> {
            FinancialTransaction tx = i.getTransactionId() == null ? null : linked.get(i.getTransactionId());
            return new CostItemResponse(i.getId(), i.getDescription(), i.getCategoryId(), i.getAmount(), i.getOptionGroup(), i.isSelected(),
                    tx == null ? null : tx.getId(), tx == null ? null : tx.getStatus(), tx == null ? null : tx.getAmount());
        }).toList();
        return new PlanResponse(event.getId(), event.getTitle(), event.getEventDate(), event.getStatus(), days, t.estimated(), t.paid(),
                t.reserved(), t.outstanding(), t.held(), t.toReserve(), t.perWeek(), itemResponses,
                entries.stream().map(r -> new ReserveResponse(r.getId(), r.getAmount(), r.getEntryDate(), r.getNote())).toList());
    }

    private static PlanTotals totals(Event event, List<EventCostItem> list, Map<UUID, FinancialTransaction> linked, BigDecimal reserved,
                                     long days) {
        List<PlanTotals.Line> lines = list.stream().map(i -> {
            FinancialTransaction tx = i.getTransactionId() == null ? null : linked.get(i.getTransactionId());
            BigDecimal paid = tx != null && tx.getStatus() == TransactionStatus.SETTLED ? tx.getAmount() : null;
            return new PlanTotals.Line(i.getAmount(), i.isSelected(), paid);
        }).toList();
        return PlanTotals.of(lines, reserved, event.getStatus() == EventStatus.SCHEDULED, days);
    }

    /** Despesas vinculadas que ainda valem (nem canceladas nem estornadas). */
    private Map<UUID, FinancialTransaction> linked(UUID userId, List<EventCostItem> list) {
        List<UUID> ids = list.stream().map(EventCostItem::getTransactionId).filter(Objects::nonNull).toList();
        if (ids.isEmpty()) return Map.of();
        return transactions.findAllById(ids).stream().filter(t -> t.getUserId().equals(userId) && counts(t))
                .collect(Collectors.toMap(FinancialTransaction::getId, Function.identity()));
    }

    private static boolean counts(FinancialTransaction t) {
        return t.getStatus() != TransactionStatus.CANCELED && !t.isReversed();
    }

    private FinancialTransaction activeExpense(UUID userId, EventCostItem item) {
        if (item.getTransactionId() == null) return null;
        return transactions.findByIdAndUserId(item.getTransactionId(), userId).filter(EventPlanService::counts).orElse(null);
    }

    /** Planejamento vale para eventos sem repetição; a trava serializa alterações do mesmo evento. */
    private Event lock(UUID userId, UUID eventId) {
        Event event = events.lockByIdAndUserId(eventId, userId).orElseThrow(EventPlanService::eventNotFound);
        if (event.getRecurrenceRuleId() != null) {
            throw new BusinessRuleException("Por enquanto o planejamento de custos vale apenas para eventos sem repetição.");
        }
        return event;
    }

    private static void assertOpen(Event event) {
        if (event.getStatus() != EventStatus.SCHEDULED) {
            throw new BusinessRuleException("Este evento já foi encerrado e a reserva dele foi liberada. Reagende o evento para mexer nela.");
        }
    }

    private BigDecimal reservedTotal(UUID userId, UUID eventId) {
        return reserves.findByUserIdAndEventIdOrderByEntryDateAscCreatedAtAsc(userId, eventId).stream()
                .map(EventReserveEntry::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private EventCostItem item(UUID userId, UUID eventId, UUID itemId) {
        return items.findByIdAndUserIdAndEventId(itemId, userId, eventId)
                .orElseThrow(() -> new NotFoundException("Item de custo não encontrado."));
    }

    /** Reaproveita a grafia de um grupo existente ("Transporte" e "transporte" são o mesmo grupo). */
    private static String group(String requested, List<EventCostItem> current, UUID editing) {
        if (requested == null || requested.isBlank()) return null;
        String name = requested.trim();
        return current.stream().filter(i -> !i.getId().equals(editing)).map(EventCostItem::getOptionGroup)
                .filter(g -> g != null && g.equalsIgnoreCase(name)).findFirst().orElse(name);
    }

    /** Cada grupo de alternativas fica com exatamente uma escolhida; item sem grupo sempre conta. */
    private static void ensureChoice(List<EventCostItem> list) {
        list.stream().filter(i -> i.getOptionGroup() == null).forEach(i -> i.setSelected(true));
        list.stream().filter(i -> i.getOptionGroup() != null)
                .collect(Collectors.groupingBy(EventCostItem::getOptionGroup, LinkedHashMap::new, Collectors.toList()))
                .values().forEach(group -> {
                    EventCostItem chosen = group.stream().filter(EventCostItem::isSelected).findFirst().orElse(group.get(0));
                    group.forEach(i -> i.setSelected(i == chosen));
                });
    }

    private UUID validCategory(UUID userId, UUID id) {
        if (id == null) return null;
        Category c = categories.findByIdAndUserId(id, userId).orElseThrow(() -> new NotFoundException("Categoria não encontrada."));
        if (!c.isActive()) throw new BusinessRuleException("A categoria está inativa.", "categoryId");
        if (c.getType() == CategoryType.INCOME) throw new BusinessRuleException("Use uma categoria de despesa.", "categoryId");
        return c.getId();
    }

    private static BigDecimal sum(List<PlanSummary> list, Function<PlanSummary, BigDecimal> value) {
        return list.stream().map(value).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static String cut(String value, int max) {
        return value.length() <= max ? value : value.substring(0, max);
    }

    private static NotFoundException eventNotFound() {
        return new NotFoundException("Evento não encontrado.");
    }
}
