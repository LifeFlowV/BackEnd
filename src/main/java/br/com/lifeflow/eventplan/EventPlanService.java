package br.com.lifeflow.eventplan;

import br.com.lifeflow.account.AccountBalanceService;
import br.com.lifeflow.account.AccountRepository;
import br.com.lifeflow.card.CardInstallment;
import br.com.lifeflow.card.CardInstallmentRepository;
import br.com.lifeflow.card.CardInvoice;
import br.com.lifeflow.card.CardInvoiceRepository;
import br.com.lifeflow.card.CardPurchase;
import br.com.lifeflow.card.CardPurchaseRepository;
import br.com.lifeflow.card.CardService;
import br.com.lifeflow.card.CreditCard;
import br.com.lifeflow.card.CreditCardRepository;
import br.com.lifeflow.card.dto.CardDtos.PurchaseRequest;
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
import br.com.lifeflow.recurrence.OccurrenceState;
import br.com.lifeflow.recurrence.OccurrenceStateRepository;
import br.com.lifeflow.recurrence.RecurrenceRule;
import br.com.lifeflow.recurrence.RecurrenceService;
import br.com.lifeflow.goal.SavingsGoalEntryRepository;
import br.com.lifeflow.transaction.FinancialTransaction;
import br.com.lifeflow.transaction.FinancialTransactionRepository;
import br.com.lifeflow.transaction.TransactionService;
import br.com.lifeflow.transaction.TransactionStatus;
import br.com.lifeflow.transaction.TransactionType;
import br.com.lifeflow.transaction.dto.TransactionRequest;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Custo estimado e reserva por evento (LF-004). A reserva é virtual: não cria lançamento nem altera saldo de conta.
 * O vínculo com o dinheiro real acontece quando um item vira despesa ou compra no cartão. Em eventos que se repetem,
 * cada data tem o próprio planejamento. Alterações travam a linha do evento, para que cliques simultâneos não registrem
 * a mesma despesa duas vezes nem deixem a reserva negativa.
 */
@Service
public class EventPlanService {

    private final EventRepository events;
    private final EventCostItemRepository items;
    private final EventReserveEntryRepository reserves;
    private final SavingsGoalEntryRepository goalEntries;
    private final CategoryRepository categories;
    private final FinancialTransactionRepository transactions;
    private final TransactionService transactionService;
    private final CardService cardService;
    private final CardPurchaseRepository purchases;
    private final CardInstallmentRepository installments;
    private final CreditCardRepository cards;
    private final RecurrenceService recurrence;
    private final OccurrenceStateRepository states;
    private final AccountRepository accounts;
    private final AccountBalanceService balances;
    private final CardInvoiceRepository invoices;
    private final Clock clock;

    public EventPlanService(EventRepository events, EventCostItemRepository items, EventReserveEntryRepository reserves, SavingsGoalEntryRepository goalEntries,
                            CategoryRepository categories, FinancialTransactionRepository transactions,
                            TransactionService transactionService, CardService cardService, CardPurchaseRepository purchases,
                            CardInstallmentRepository installments, CreditCardRepository cards, RecurrenceService recurrence,
                            OccurrenceStateRepository states, AccountRepository accounts, AccountBalanceService balances,
                            CardInvoiceRepository invoices, Clock clock) {
        this.events = events;
        this.items = items;
        this.reserves = reserves;
        this.goalEntries = goalEntries;
        this.categories = categories;
        this.transactions = transactions;
        this.transactionService = transactionService;
        this.cardService = cardService;
        this.purchases = purchases;
        this.installments = installments;
        this.cards = cards;
        this.recurrence = recurrence;
        this.states = states;
        this.accounts = accounts;
        this.balances = balances;
        this.invoices = invoices;
        this.clock = clock;
    }

    /** O que está sendo planejado: um evento, ou uma data de um evento que se repete ({@code occurrence} preenchida). */
    private record Target(Event event, LocalDate occurrence, LocalDate date, EventStatus status, boolean offSeries) {
        UUID userId() { return event.getUserId(); }
        UUID eventId() { return event.getId(); }
    }

    private record Key(UUID eventId, LocalDate occurrence) { }

    private record CardLink(UUID purchaseId, String cardName, int installments, BigDecimal total, BigDecimal paid) { }

    private record Links(Map<UUID, FinancialTransaction> expenses, Map<UUID, CardLink> purchases) {
        FinancialTransaction expense(EventCostItem i) {
            return i.getTransactionId() == null ? null : expenses.get(i.getTransactionId());
        }

        CardLink purchase(EventCostItem i) {
            return i.getCardPurchaseId() == null ? null : purchases.get(i.getCardPurchaseId());
        }
    }

    @Transactional(readOnly = true)
    public PlanResponse get(UUID userId, UUID eventId, LocalDate occurrence) {
        Event event = events.findByIdAndUserId(eventId, userId).orElseThrow(EventPlanService::eventNotFound);
        return response(target(event, occurrence));
    }

    @Transactional(readOnly = true)
    public PlansOverview overview(UUID userId) {
        List<EventCostItem> allItems = items.findByUserIdOrderByCreatedAtAsc(userId);
        Map<Key, List<EventCostItem>> itemsByKey = allItems.stream()
                .collect(Collectors.groupingBy(i -> new Key(i.getEventId(), i.getOccurrenceDate())));
        Map<Key, BigDecimal> reservedByKey = reserves.findByUserId(userId).stream().collect(Collectors.toMap(
                r -> new Key(r.getEventId(), r.getOccurrenceDate()), EventReserveEntry::getAmount, BigDecimal::add));
        Set<Key> keys = new HashSet<>(itemsByKey.keySet());
        keys.addAll(reservedByKey.keySet());
        Links links = links(userId, allItems);

        Map<UUID, Event> byId = events.findAllById(keys.stream().map(Key::eventId).collect(Collectors.toSet())).stream()
                .filter(e -> e.getUserId().equals(userId)).collect(Collectors.toMap(Event::getId, Function.identity()));
        LocalDate today = LocalDate.now(clock);
        List<PlanSummary> summaries = keys.stream()
                .filter(k -> byId.containsKey(k.eventId()))
                .map(k -> {
                    Target target = existing(byId.get(k.eventId()), k.occurrence());
                    long days = ChronoUnit.DAYS.between(today, target.date());
                    PlanTotals t = totals(target, itemsByKey.getOrDefault(k, List.of()), links,
                            reservedByKey.getOrDefault(k, BigDecimal.ZERO), days);
                    return new PlanSummary(target.eventId(), target.occurrence(), target.offSeries(), target.event().getTitle(),
                            target.date(), target.status(), days, t.estimated(), t.paid(), t.reserved(), t.held(), t.toReserve(), t.perWeek());
                })
                // Primeiro os abertos, do mais próximo para o mais distante; depois os encerrados, do mais recente para o antigo.
                .sorted(Comparator.<PlanSummary, Boolean>comparing(s -> s.status() != EventStatus.SCHEDULED)
                        .thenComparingLong(s -> s.status() == EventStatus.SCHEDULED ? s.daysUntil() : -s.daysUntil())
                        .thenComparing(PlanSummary::title))
                .toList();

        BigDecimal balance = accounts.findByUserId(userId).stream().filter(a -> !a.isArchived()).map(balances::current)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal held = sum(summaries, PlanSummary::held);
        BigDecimal goalsSaved = goalEntries.totalSaved(userId);
        return new PlansOverview(balance, held, heldInBills(summaries, itemsByKey, links, today), goalsSaved,
                balance.subtract(held).subtract(goalsSaved), sum(summaries, PlanSummary::toReserve), summaries);
    }

    @Transactional
    public PlanResponse addItem(UUID userId, UUID eventId, LocalDate occurrence, CostItemRequest req) {
        Target target = lock(userId, eventId, occurrence);
        assertInSeries(target);
        List<EventCostItem> current = itemsOf(target);
        String group = group(req.optionGroup(), current, null);
        EventCostItem item = new EventCostItem(userId, eventId, target.occurrence());
        item.fill(req.description().trim(), validCategory(userId, req.categoryId()), MoneyRules.round(req.amount()), group);
        item.setSelected(group == null || current.stream().noneMatch(i -> group.equals(i.getOptionGroup())));
        items.saveAndFlush(item);
        return response(target);
    }

    @Transactional
    public PlanResponse updateItem(UUID userId, UUID eventId, LocalDate occurrence, UUID itemId, CostItemRequest req) {
        Target target = lock(userId, eventId, occurrence);
        EventCostItem item = item(target, itemId);
        List<EventCostItem> current = itemsOf(target);
        String oldGroup = item.getOptionGroup();
        String group = group(req.optionGroup(), current, itemId);
        if (!Objects.equals(oldGroup, group)) {
            if (isLinked(userId, item)) {
                throw new BusinessRuleException("Este item já tem uma despesa registrada e não pode mudar de grupo.", "optionGroup");
            }
            item.setSelected(group == null || current.stream().noneMatch(i -> !i.getId().equals(itemId) && group.equals(i.getOptionGroup())));
        }
        // Manter a categoria atual é sempre permitido, mesmo que ela tenha sido desativada depois.
        UUID categoryId = Objects.equals(item.getCategoryId(), req.categoryId()) ? item.getCategoryId() : validCategory(userId, req.categoryId());
        item.fill(req.description().trim(), categoryId, MoneyRules.round(req.amount()), group);
        ensureChoice(current);
        items.flush();
        return response(target);
    }

    @Transactional
    public PlanResponse deleteItem(UUID userId, UUID eventId, LocalDate occurrence, UUID itemId) {
        Target target = lock(userId, eventId, occurrence);
        EventCostItem item = item(target, itemId);
        FinancialTransaction expense = activeExpense(userId, item);
        if (expense != null && expense.getStatus() == TransactionStatus.SETTLED) {
            throw new BusinessRuleException("Este item já foi pago. Estorne a despesa em Transações antes de excluí-lo.");
        }
        CardLink purchase = links(userId, List.of(item)).purchase(item);
        if (purchase != null && purchase.paid().signum() > 0) {
            throw new BusinessRuleException("Este item já teve parcela paga no cartão. Desfaça o vínculo com a compra antes de excluí-lo.");
        }
        // A conta a pagar nasceu deste item: sem ele, continuaria cobrando em Transações. Fica cancelada, no histórico.
        // A compra no cartão não é tocada, porque ela já está na fatura.
        if (expense != null) transactionService.cancel(userId, expense.getId());
        items.delete(item);
        items.flush();
        ensureChoice(itemsOf(target));
        items.flush();
        return response(target);
    }

    /** Escolhe uma alternativa: as demais do grupo deixam de contar na estimativa. */
    @Transactional
    public PlanResponse select(UUID userId, UUID eventId, LocalDate occurrence, UUID itemId) {
        Target target = lock(userId, eventId, occurrence);
        EventCostItem chosen = item(target, itemId);
        if (chosen.getOptionGroup() != null) {
            List<EventCostItem> siblings = itemsOf(target).stream()
                    .filter(i -> chosen.getOptionGroup().equals(i.getOptionGroup())).toList();
            if (siblings.stream().anyMatch(i -> !i.getId().equals(itemId) && isLinked(userId, i))) {
                throw new BusinessRuleException("Outra alternativa deste grupo já tem despesa registrada.");
            }
            siblings.forEach(i -> i.setSelected(i.getId().equals(itemId)));
            items.flush();
        }
        return response(target);
    }

    /** Transforma a estimativa em despesa real (paga) ou em conta a pagar. */
    @Transactional
    public PlanResponse registerExpense(UUID userId, UUID eventId, LocalDate occurrence, UUID itemId, ExpenseRequest req) {
        Target target = lock(userId, eventId, occurrence);
        EventCostItem item = payable(target, itemId);

        LocalDate date = req.date() != null ? req.date() : LocalDate.now(clock);
        BigDecimal amount = req.amount() != null ? req.amount() : item.getAmount();
        var created = transactionService.create(userId, new TransactionRequest(TransactionType.EXPENSE, description(item, target), amount,
                date, req.paid() ? null : date, req.accountId(), item.getCategoryId(), null, req.paid(), req.paid() ? date : null, null, null));
        item.setTransactionId(created.id());
        items.saveAndFlush(item);
        return response(target);
    }

    /** Lança a compra no cartão a partir do item, ou vincula uma compra que já está em Cartões. */
    @Transactional
    public PlanResponse registerCardPurchase(UUID userId, UUID eventId, LocalDate occurrence, UUID itemId, CardPurchaseLinkRequest req) {
        Target target = lock(userId, eventId, occurrence);
        EventCostItem item = payable(target, itemId);

        UUID purchaseId;
        if (req.purchaseId() != null) {
            purchaseId = purchases.findByIdAndUserId(req.purchaseId(), userId)
                    .orElseThrow(() -> new NotFoundException("Compra não encontrada.")).getId();
            if (items.existsByCardPurchaseId(purchaseId)) {
                throw new BusinessRuleException("Esta compra já está vinculada a um item de evento.", "purchaseId");
            }
        } else {
            if (req.cardId() == null) throw new BusinessRuleException("Informe o cartão.", "cardId");
            purchaseId = cardService.createPurchase(userId, new PurchaseRequest(req.cardId(), description(item, target),
                    req.amount() != null ? req.amount() : item.getAmount(), req.installments() != null ? req.installments() : 1,
                    req.date() != null ? req.date() : LocalDate.now(clock), item.getCategoryId(), null)).id();
        }
        item.setTransactionId(null);   // sobra de uma despesa cancelada ou estornada
        item.setCardPurchaseId(purchaseId);
        items.saveAndFlush(item);
        return response(target);
    }

    /** Desfaz só o vínculo: a compra continua em Cartões. */
    @Transactional
    public PlanResponse unlinkCardPurchase(UUID userId, UUID eventId, LocalDate occurrence, UUID itemId) {
        Target target = lock(userId, eventId, occurrence);
        item(target, itemId).setCardPurchaseId(null);
        items.flush();
        return response(target);
    }

    /** Repete numa data os custos já listados em outra (sem as despesas). */
    @Transactional
    public PlanResponse copyItems(UUID userId, UUID eventId, LocalDate occurrence) {
        Target target = lock(userId, eventId, occurrence);
        assertInSeries(target);
        if (!itemsOf(target).isEmpty()) throw new BusinessRuleException("Esta data já tem custos listados.");
        LocalDate source = copySource(target);
        if (source == null) throw new BusinessRuleException("Ainda não há outra data com custos para copiar.");
        for (EventCostItem original : items.findByUserIdAndEventIdOrderByCreatedAtAsc(userId, eventId)) {
            if (!source.equals(original.getOccurrenceDate())) continue;
            EventCostItem copy = new EventCostItem(userId, eventId, target.occurrence());
            copy.fill(original.getDescription(), usableCategory(userId, original.getCategoryId()), original.getAmount(), original.getOptionGroup());
            copy.setSelected(original.isSelected());
            // Um a um, para a data de criação manter a ordem da lista original.
            items.saveAndFlush(copy);
        }
        return response(target);
    }

    @Transactional
    public PlanResponse addReserve(UUID userId, UUID eventId, LocalDate occurrence, ReserveRequest req) {
        Target target = lock(userId, eventId, occurrence);
        assertInSeries(target);
        assertOpen(target);
        BigDecimal amount = MoneyRules.round(req.amount());
        if (amount.signum() == 0) throw new BusinessRuleException("Informe um valor diferente de zero.", "amount");
        LocalDate today = LocalDate.now(clock);
        LocalDate date = req.date() != null ? req.date() : today;
        if (date.isAfter(today)) throw new BusinessRuleException("A data da reserva não pode ser futura.", "date");
        if (reservedTotal(target).add(amount).signum() < 0) {
            throw new BusinessRuleException("Não é possível liberar mais do que está guardado.", "amount");
        }
        String note = req.note() == null || req.note().isBlank() ? null : req.note().trim();
        reserves.saveAndFlush(new EventReserveEntry(userId, eventId, target.occurrence(), amount, date, note));
        return response(target);
    }

    @Transactional
    public PlanResponse deleteReserve(UUID userId, UUID eventId, LocalDate occurrence, UUID reserveId) {
        Target target = lock(userId, eventId, occurrence);
        assertOpen(target);
        EventReserveEntry entry = reserves.findByIdAndUserIdAndEventId(reserveId, userId, eventId)
                .filter(r -> Objects.equals(r.getOccurrenceDate(), target.occurrence()))
                .orElseThrow(() -> new NotFoundException("Reserva não encontrada."));
        if (reservedTotal(target).subtract(entry.getAmount()).signum() < 0) {
            throw new BusinessRuleException("Excluir esta reserva deixaria o total guardado negativo.");
        }
        reserves.delete(entry);
        reserves.flush();
        return response(target);
    }

    // ---------- internos ----------

    private PlanResponse response(Target target) {
        UUID userId = target.userId();
        List<EventCostItem> list = itemsOf(target);
        List<EventReserveEntry> entries = reservesOf(target);
        Links links = links(userId, list);
        long days = ChronoUnit.DAYS.between(LocalDate.now(clock), target.date());
        BigDecimal reserved = entries.stream().map(EventReserveEntry::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        PlanTotals t = totals(target, list, links, reserved, days);
        List<CostItemResponse> itemResponses = list.stream().map(i -> {
            FinancialTransaction tx = links.expense(i);
            CardLink card = links.purchase(i);
            return new CostItemResponse(i.getId(), i.getDescription(), i.getCategoryId(), i.getAmount(), i.getOptionGroup(), i.isSelected(),
                    tx == null ? null : tx.getId(), tx == null ? null : tx.getStatus(), tx == null ? null : tx.getAmount(),
                    card == null ? null : card.purchaseId(), card == null ? null : card.cardName(),
                    card == null ? null : card.installments(), card == null ? null : card.total(), card == null ? null : card.paid());
        }).toList();
        LocalDate copyFrom = list.isEmpty() && !target.offSeries() ? copySource(target) : null;
        return new PlanResponse(target.eventId(), target.occurrence(), target.offSeries(), copyFrom, target.event().getTitle(),
                target.date(), target.status(), days, t.estimated(), t.paid(), t.reserved(), t.outstanding(), t.held(), t.toReserve(),
                t.perWeek(), itemResponses,
                entries.stream().map(r -> new ReserveResponse(r.getId(), r.getAmount(), r.getEntryDate(), r.getNote())).toList());
    }

    private static PlanTotals totals(Target target, List<EventCostItem> list, Links links, BigDecimal reserved, long days) {
        List<PlanTotals.Line> lines = list.stream().map(i -> {
            CardLink card = links.purchase(i);
            if (card != null) return new PlanTotals.Line(i.getAmount(), i.isSelected(), card.paid(), card.total().subtract(card.paid()));
            FinancialTransaction tx = links.expense(i);
            if (tx == null) return new PlanTotals.Line(i.getAmount(), i.isSelected(), BigDecimal.ZERO, i.getAmount());
            boolean settled = tx.getStatus() == TransactionStatus.SETTLED;
            return new PlanTotals.Line(i.getAmount(), i.isSelected(), settled ? tx.getAmount() : BigDecimal.ZERO,
                    settled ? BigDecimal.ZERO : tx.getAmount());
        }).toList();
        return PlanTotals.of(lines, reserved, target.status() == EventStatus.SCHEDULED, days);
    }

    /**
     * Quanto do guardado é para contas que o início já desconta em "a pagar" e "atrasadas": contas a pagar e faturas
     * que vencem até o fim deste mês, olhando os mesmos 180 dias para trás que a tela.
     */
    private BigDecimal heldInBills(List<PlanSummary> summaries, Map<Key, List<EventCostItem>> itemsByKey, Links links, LocalDate today) {
        LocalDate from = today.minusDays(180);
        LocalDate to = YearMonth.from(today).atEndOfMonth();
        Predicate<LocalDate> billed = date -> !date.isBefore(from) && !date.isAfter(to);

        Set<UUID> purchaseIds = links.purchases().keySet();
        List<CardInstallment> open = purchaseIds.isEmpty() ? List.of()
                : installments.findByPurchaseIdIn(purchaseIds).stream().filter(p -> p.getPaidDate() == null).toList();
        Set<UUID> billedInvoices = invoices.findAllById(open.stream().map(CardInstallment::getInvoiceId).collect(Collectors.toSet()))
                .stream().filter(i -> billed.test(i.getDueDate())).map(CardInvoice::getId).collect(Collectors.toSet());
        Map<UUID, BigDecimal> billedByPurchase = open.stream().filter(p -> billedInvoices.contains(p.getInvoiceId()))
                .collect(Collectors.toMap(CardInstallment::getPurchaseId, CardInstallment::getAmount, BigDecimal::add));

        return sum(summaries, plan -> {
            BigDecimal due = BigDecimal.ZERO;
            for (EventCostItem item : itemsByKey.getOrDefault(new Key(plan.eventId(), plan.occurrenceDate()), List.of())) {
                CardLink card = links.purchase(item);
                FinancialTransaction tx = links.expense(item);
                if (card != null) {
                    due = due.add(billedByPurchase.getOrDefault(card.purchaseId(), BigDecimal.ZERO));
                } else if (tx != null && tx.getStatus() == TransactionStatus.PLANNED
                        && billed.test(tx.getDueDate() != null ? tx.getDueDate() : tx.getCompetenceDate())) {
                    due = due.add(tx.getAmount());
                }
            }
            return plan.held().min(due);
        });
    }

    /** Despesas que ainda valem (nem canceladas nem estornadas) e compras no cartão vinculadas aos itens. */
    private Links links(UUID userId, List<EventCostItem> list) {
        List<UUID> txIds = list.stream().map(EventCostItem::getTransactionId).filter(Objects::nonNull).toList();
        Map<UUID, FinancialTransaction> expenses = txIds.isEmpty() ? Map.of()
                : transactions.findAllById(txIds).stream().filter(t -> t.getUserId().equals(userId) && counts(t))
                        .collect(Collectors.toMap(FinancialTransaction::getId, Function.identity()));

        List<UUID> purchaseIds = list.stream().map(EventCostItem::getCardPurchaseId).filter(Objects::nonNull).toList();
        if (purchaseIds.isEmpty()) return new Links(expenses, Map.of());
        Map<UUID, BigDecimal> paid = installments.findByPurchaseIdIn(purchaseIds).stream().filter(p -> p.getPaidDate() != null)
                .collect(Collectors.toMap(CardInstallment::getPurchaseId, CardInstallment::getAmount, BigDecimal::add));
        Map<UUID, String> cardNames = cards.findByUserId(userId).stream().collect(Collectors.toMap(CreditCard::getId, CreditCard::getName));
        Map<UUID, CardLink> linked = purchases.findAllById(purchaseIds).stream().filter(p -> p.getUserId().equals(userId))
                .collect(Collectors.toMap(CardPurchase::getId, p -> new CardLink(p.getId(), cardNames.get(p.getCardId()),
                        p.getInstallmentsCount(), p.getTotalAmount(), paid.getOrDefault(p.getId(), BigDecimal.ZERO))));
        return new Links(expenses, linked);
    }

    private static boolean counts(FinancialTransaction t) {
        return t.getStatus() != TransactionStatus.CANCELED && !t.isReversed();
    }

    private FinancialTransaction activeExpense(UUID userId, EventCostItem item) {
        if (item.getTransactionId() == null) return null;
        return transactions.findByIdAndUserId(item.getTransactionId(), userId).filter(EventPlanService::counts).orElse(null);
    }

    private boolean isLinked(UUID userId, EventCostItem item) {
        return item.getCardPurchaseId() != null || activeExpense(userId, item) != null;
    }

    /** Item que ainda pode receber uma despesa ou compra. */
    private EventCostItem payable(Target target, UUID itemId) {
        EventCostItem item = item(target, itemId);
        if (!item.isSelected()) throw new BusinessRuleException("Escolha esta alternativa antes de registrar a despesa.");
        if (isLinked(target.userId(), item)) throw new BusinessRuleException("Este item já tem uma despesa registrada.");
        return item;
    }

    private static String description(EventCostItem item, Target target) {
        return cut(item.getDescription() + " · " + target.event().getTitle(), 120);
    }

    /** A trava no evento serializa alterações do mesmo planejamento. */
    private Target lock(UUID userId, UUID eventId, LocalDate occurrence) {
        Event event = events.lockByIdAndUserId(eventId, userId).orElseThrow(EventPlanService::eventNotFound);
        return target(event, occurrence);
    }

    /** Valida a data pedida: tem que ser da série, ou já ter algo planejado (data que saiu da série). */
    private Target target(Event event, LocalDate occurrence) {
        if (event.getRecurrenceRuleId() == null) return existing(event, null);
        if (occurrence == null) {
            throw new BusinessRuleException("Este evento se repete: escolha a data que quer planejar.", "occurrence");
        }
        Target target = existing(event, occurrence);
        if (target.offSeries() && itemsOf(target).isEmpty() && reservesOf(target).isEmpty()) {
            throw new NotFoundException("Esta data não faz parte da repetição do evento.");
        }
        return target;
    }

    private Target existing(Event event, LocalDate occurrence) {
        if (event.getRecurrenceRuleId() == null || occurrence == null) {
            return new Target(event, null, event.getEventDate(), event.getStatus(), false);
        }
        RecurrenceRule rule = recurrence.require(event.getUserId(), event.getRecurrenceRuleId());
        if (!recurrence.occursOn(rule, occurrence)) return new Target(event, occurrence, occurrence, EventStatus.CANCELED, true);
        EventStatus status = states.findByItemTypeAndItemIdAndOccurrenceDate("EVENT", event.getId(), occurrence)
                .map(OccurrenceState::getStatus).map(EventStatus::valueOf).orElse(EventStatus.SCHEDULED);
        return new Target(event, occurrence, occurrence, status, false);
    }

    /** A data anterior mais próxima que tem custos; se não houver, a próxima depois dela. */
    private LocalDate copySource(Target target) {
        if (target.occurrence() == null) return null;
        TreeSet<LocalDate> dates = items.findByUserIdAndEventIdOrderByCreatedAtAsc(target.userId(), target.eventId()).stream()
                .map(EventCostItem::getOccurrenceDate).filter(d -> d != null && !d.equals(target.occurrence()))
                .collect(Collectors.toCollection(TreeSet::new));
        LocalDate before = dates.lower(target.occurrence());
        return before != null ? before : dates.higher(target.occurrence());
    }

    private List<EventCostItem> itemsOf(Target target) {
        return items.findByUserIdAndEventIdOrderByCreatedAtAsc(target.userId(), target.eventId()).stream()
                .filter(i -> Objects.equals(i.getOccurrenceDate(), target.occurrence())).toList();
    }

    private List<EventReserveEntry> reservesOf(Target target) {
        return reserves.findByUserIdAndEventIdOrderByEntryDateAscCreatedAtAsc(target.userId(), target.eventId()).stream()
                .filter(r -> Objects.equals(r.getOccurrenceDate(), target.occurrence())).toList();
    }

    private static void assertInSeries(Target target) {
        if (target.offSeries()) {
            throw new BusinessRuleException("Esta data saiu da repetição do evento. Planeje uma das datas atuais.");
        }
    }

    private static void assertOpen(Target target) {
        if (target.status() != EventStatus.SCHEDULED) {
            throw new BusinessRuleException("Este evento já foi encerrado e a reserva dele foi liberada. Reagende o evento para mexer nela.");
        }
    }

    private BigDecimal reservedTotal(Target target) {
        return reservesOf(target).stream().map(EventReserveEntry::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private EventCostItem item(Target target, UUID itemId) {
        return items.findByIdAndUserIdAndEventId(itemId, target.userId(), target.eventId())
                .filter(i -> Objects.equals(i.getOccurrenceDate(), target.occurrence()))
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

    private UUID usableCategory(UUID userId, UUID id) {
        if (id == null) return null;
        return categories.findByIdAndUserId(id, userId).filter(Category::isActive).map(Category::getId).orElse(null);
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
