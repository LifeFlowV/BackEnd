package br.com.lifeflow.report;

import br.com.lifeflow.account.Account;
import br.com.lifeflow.account.AccountBalanceService;
import br.com.lifeflow.account.AccountRepository;
import br.com.lifeflow.calendar.CalendarService;
import br.com.lifeflow.calendar.dto.CalendarItem;
import br.com.lifeflow.card.*;
import br.com.lifeflow.category.Category;
import br.com.lifeflow.category.CategoryRepository;
import br.com.lifeflow.common.exception.BusinessRuleException;
import br.com.lifeflow.debt.DebtService;
import br.com.lifeflow.paymentmethod.PaymentMethod;
import br.com.lifeflow.paymentmethod.PaymentMethodKind;
import br.com.lifeflow.paymentmethod.PaymentMethodRepository;
import br.com.lifeflow.report.dto.ReportDtos.*;
import br.com.lifeflow.transaction.*;
import jakarta.persistence.criteria.Predicate;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Relatórios. Todos partem do mesmo "livro" de lançamentos (ADR-017): receitas e despesas liquidadas pelas regras de
 * {@link TransactionRules} + parcelas de cartão pelo mês de vencimento da fatura. Assim dashboard, relatórios e filtros batem.
 */
@Service
public class ReportService {

    /** Uma linha do livro de receitas/despesas. */
    record Entry(LocalDate date, BigDecimal amount, boolean income, UUID categoryId, String methodName, UUID cardId, String cardName, UUID accountId) { }

    static final Set<String> FINANCIAL_TYPES = Set.of("BILL", "RECURRING_BILL", "DEBT_INSTALLMENT", "INVOICE_DUE");

    private final FinancialTransactionRepository txs;
    private final CardInvoiceRepository invoices;
    private final CardInstallmentRepository installments;
    private final CardPurchaseRepository purchases;
    private final CreditCardRepository cards;
    private final CategoryRepository categories;
    private final PaymentMethodRepository methods;
    private final AccountRepository accounts;
    private final AccountBalanceService balances;
    private final DebtService debts;
    private final CalendarService calendar;
    private final Clock clock;

    public ReportService(FinancialTransactionRepository txs, CardInvoiceRepository invoices, CardInstallmentRepository installments,
                         CardPurchaseRepository purchases, CreditCardRepository cards, CategoryRepository categories,
                         PaymentMethodRepository methods, AccountRepository accounts, AccountBalanceService balances, DebtService debts,
                         CalendarService calendar, Clock clock) {
        this.txs = txs;
        this.invoices = invoices;
        this.installments = installments;
        this.purchases = purchases;
        this.cards = cards;
        this.categories = categories;
        this.methods = methods;
        this.accounts = accounts;
        this.balances = balances;
        this.debts = debts;
        this.calendar = calendar;
        this.clock = clock;
    }

    public record Filters(UUID categoryId, UUID accountId, UUID paymentMethodId) {
        static final Filters NONE = new Filters(null, null, null);
    }

    // ---------- livro de lançamentos ----------

    List<Entry> ledger(UUID userId, LocalDate from, LocalDate to, Filters f) {
        Set<UUID> categoryIds = f.categoryId() == null ? null : expand(userId, f.categoryId());
        Specification<FinancialTransaction> spec = (root, q, cb) -> {
            List<Predicate> p = new ArrayList<>();
            p.add(cb.equal(root.get("userId"), userId));
            p.add(cb.equal(root.get("status"), TransactionStatus.SETTLED));
            p.add(cb.greaterThanOrEqualTo(root.<LocalDate>get("settledDate"), from));
            p.add(cb.lessThanOrEqualTo(root.<LocalDate>get("settledDate"), to));
            if (f.accountId() != null) p.add(cb.equal(root.get("accountId"), f.accountId()));
            if (f.paymentMethodId() != null) p.add(cb.equal(root.get("paymentMethodId"), f.paymentMethodId()));
            if (categoryIds != null) p.add(root.get("categoryId").in(categoryIds));
            return cb.and(p.toArray(new Predicate[0]));
        };
        Map<UUID, String> methodNames = methods.findByUserId(userId).stream().collect(Collectors.toMap(PaymentMethod::getId, PaymentMethod::getName));
        List<Entry> out = new ArrayList<>();
        for (FinancialTransaction t : txs.findAll(spec)) {
            boolean income = TransactionRules.isIncome(t);
            if (!income && !TransactionRules.isExpense(t)) continue;
            out.add(new Entry(t.getSettledDate(), t.getAmount(), income, t.getCategoryId(), t.getPaymentMethodId() == null ? "Não informada" : methodNames.getOrDefault(t.getPaymentMethodId(), "Outra"),
                    null, null, t.getAccountId()));
        }
        out.addAll(cardEntries(userId, from, to, f, categoryIds));
        return out;
    }

    private List<Entry> cardEntries(UUID userId, LocalDate from, LocalDate to, Filters f, Set<UUID> categoryIds) {
        if (f.paymentMethodId() != null) {
            PaymentMethod m = methods.findByIdAndUserId(f.paymentMethodId(), userId).orElse(null);
            if (m == null || m.getKind() != PaymentMethodKind.CREDIT_CARD) return List.of();
        }
        Map<UUID, CardInvoice> due = invoices.findByUserIdAndDueDateBetween(userId, from, to).stream().collect(Collectors.toMap(CardInvoice::getId, Function.identity()));
        if (due.isEmpty()) return List.of();
        Map<UUID, CreditCard> cardById = cards.findByUserId(userId).stream().collect(Collectors.toMap(CreditCard::getId, Function.identity()));
        Map<UUID, CardPurchase> purchaseById = purchases.findByUserId(userId).stream().collect(Collectors.toMap(CardPurchase::getId, Function.identity()));
        List<Entry> out = new ArrayList<>();
        for (CardInstallment i : installments.findByInvoiceIdIn(due.keySet())) {
            CardInvoice inv = due.get(i.getInvoiceId());
            CreditCard card = cardById.get(inv.getCardId());
            CardPurchase purchase = purchaseById.get(i.getPurchaseId());
            if (f.accountId() != null && !f.accountId().equals(card.getPaymentAccountId())) continue;
            if (categoryIds != null && (purchase.getCategoryId() == null || !categoryIds.contains(purchase.getCategoryId()))) continue;
            out.add(new Entry(inv.getDueDate(), i.getAmount(), false, purchase.getCategoryId(), "Cartão de crédito", card.getId(), card.getName(), card.getPaymentAccountId()));
        }
        return out;
    }

    // ---------- relatório financeiro ----------

    @Transactional(readOnly = true)
    public FinancialReport financial(UUID userId, LocalDate from, LocalDate to, Filters f) {
        validatePeriod(from, to, 1830);
        List<Entry> entries = ledger(userId, from, to, f);
        BigDecimal income = sum(entries, Entry::income), expense = sum(entries, e -> !e.income());
        return new FinancialReport(from, to, income, expense, monthly(entries, YearMonth.from(from), YearMonth.from(to)),
                byCategory(userId, entries), byMethod(entries), byCard(entries));
    }

    List<MonthlyPoint> monthly(List<Entry> entries, YearMonth first, YearMonth last) {
        Map<YearMonth, BigDecimal> inc = new HashMap<>(), exp = new HashMap<>();
        entries.forEach(e -> (e.income() ? inc : exp).merge(YearMonth.from(e.date()), e.amount(), BigDecimal::add));
        List<MonthlyPoint> out = new ArrayList<>();
        for (YearMonth m = first; !m.isAfter(last); m = m.plusMonths(1)) {
            BigDecimal i = inc.getOrDefault(m, BigDecimal.ZERO), x = exp.getOrDefault(m, BigDecimal.ZERO);
            out.add(new MonthlyPoint(m.toString(), i, x, i.subtract(x)));
        }
        return out;
    }

    List<CategoryTotal> byCategory(UUID userId, List<Entry> entries) {
        Map<UUID, Category> byId = categories.findByUserId(userId).stream().collect(Collectors.toMap(Category::getId, Function.identity()));
        Map<UUID, BigDecimal> totals = new HashMap<>();
        UUID none = new UUID(0, 0);
        entries.stream().filter(e -> !e.income()).forEach(e -> totals.merge(e.categoryId() == null ? none : e.categoryId(), e.amount(), BigDecimal::add));
        return totals.entrySet().stream().map(en -> {
            Category c = byId.get(en.getKey());
            Category parent = c == null || c.getParentId() == null ? null : byId.get(c.getParentId());
            return new CategoryTotal(c == null ? null : c.getId(), c == null ? "Sem categoria" : c.getName(), parent == null ? null : parent.getId(), parent == null ? null : parent.getName(), en.getValue());
        }).sorted(Comparator.comparing(CategoryTotal::amount).reversed()).toList();
    }

    List<NamedTotal> byMethod(List<Entry> entries) {
        return group(entries.stream().filter(e -> !e.income()).toList(), Entry::methodName);
    }

    List<NamedTotal> byCard(List<Entry> entries) {
        return group(entries.stream().filter(e -> e.cardName() != null).toList(), Entry::cardName);
    }

    private static List<NamedTotal> group(List<Entry> entries, Function<Entry, String> key) {
        Map<String, BigDecimal> m = new HashMap<>();
        entries.forEach(e -> m.merge(key.apply(e), e.amount(), BigDecimal::add));
        return m.entrySet().stream().map(e -> new NamedTotal(e.getKey(), e.getValue())).sorted(Comparator.comparing(NamedTotal::amount).reversed()).toList();
    }

    // ---------- saldo e dívidas no tempo ----------

    @Transactional(readOnly = true)
    public List<MonthValue> balanceHistory(UUID userId, int months) {
        LocalDate today = LocalDate.now(clock);
        List<Account> active = accounts.findByUserId(userId).stream().filter(a -> !a.isArchived()).toList();
        List<MonthValue> out = new ArrayList<>();
        for (int k = months - 1; k >= 0; k--) {
            YearMonth m = YearMonth.from(today).minusMonths(k);
            LocalDate asOf = k == 0 ? today : m.atEndOfMonth();
            BigDecimal total = BigDecimal.ZERO;
            for (Account a : active) if (!a.getOpeningDate().isAfter(asOf)) total = total.add(balances.current(a, asOf));
            out.add(new MonthValue(m.toString(), total));
        }
        return out;
    }

    List<MonthValue> debtHistory(UUID userId, int months) {
        LocalDate today = LocalDate.now(clock);
        List<MonthValue> out = new ArrayList<>();
        for (int k = months - 1; k >= 0; k--) {
            YearMonth m = YearMonth.from(today).minusMonths(k);
            out.add(new MonthValue(m.toString(), debts.remainingAt(userId, k == 0 ? today : m.atEndOfMonth())));
        }
        return out;
    }

    // ---------- obrigações futuras ----------

    @Transactional(readOnly = true)
    public ObligationsReport obligations(UUID userId, int months) {
        LocalDate today = LocalDate.now(clock);
        YearMonth first = YearMonth.from(today);
        List<CalendarItem> items = calendar.items(userId, first.atDay(1), first.plusMonths(months - 1L).atEndOfMonth(), FINANCIAL_TYPES, null, null);
        List<ObligationMonth> future = new ArrayList<>();
        for (int k = 0; k < months; k++) {
            YearMonth m = first.plusMonths(k);
            Map<String, BigDecimal> by = new HashMap<>();
            items.stream().filter(i -> !i.done() && "OUT".equals(i.direction()) && YearMonth.from(i.date()).equals(m)).forEach(i -> by.merge(i.type(), i.amount() == null ? BigDecimal.ZERO : i.amount(), BigDecimal::add));
            BigDecimal d = by.getOrDefault("DEBT_INSTALLMENT", BigDecimal.ZERO), c = by.getOrDefault("INVOICE_DUE", BigDecimal.ZERO),
                    r = by.getOrDefault("RECURRING_BILL", BigDecimal.ZERO), o = by.getOrDefault("BILL", BigDecimal.ZERO);
            future.add(new ObligationMonth(m.toString(), d, c, r, o, d.add(c).add(r).add(o)));
        }
        // pago por mês: pagamentos de fatura + pagamentos de dívida (saídas de caixa dessas origens)
        LocalDate start = first.minusMonths(11).atDay(1);
        Specification<FinancialTransaction> spec = (root, q, cb) -> cb.and(cb.equal(root.get("userId"), userId), cb.equal(root.get("status"), TransactionStatus.SETTLED),
                root.get("sourceType").in(SourceType.DEBT_PAYMENT, SourceType.INVOICE_PAYMENT), cb.greaterThanOrEqualTo(root.<LocalDate>get("settledDate"), start));
        Map<YearMonth, BigDecimal> paid = new HashMap<>();
        txs.findAll(spec).stream().filter(t -> !t.isReversed() && t.getReversalOfId() == null).forEach(t -> paid.merge(YearMonth.from(t.getSettledDate()), t.getAmount(), BigDecimal::add));
        List<MonthValue> paidSeries = new ArrayList<>();
        for (int k = 11; k >= 0; k--) { YearMonth m = first.minusMonths(k); paidSeries.add(new MonthValue(m.toString(), paid.getOrDefault(m, BigDecimal.ZERO))); }
        return new ObligationsReport(future, paidSeries, debts.remainingAt(userId, today), debtHistory(userId, 12));
    }

    // ---------- produtividade ----------

    @Transactional(readOnly = true)
    public ProductivityReport productivity(UUID userId, LocalDate from, LocalDate to) {
        validatePeriod(from, to, 400);
        LocalDate today = LocalDate.now(clock);
        List<CalendarItem> items = calendar.items(userId, from, to, Set.of("TASK", "EVENT"), null, null);
        int done = 0, pending = 0, overdue = 0, canceled = 0, eDone = 0, eNot = 0, eSched = 0, eCanceled = 0;
        double hours = 0;
        for (CalendarItem i : items) {
            boolean isCanceled = "CANCELED".equals(i.status());
            if (i.type().equals("TASK")) {
                if (isCanceled) canceled++; else if (i.done()) done++; else { pending++; if (i.overdue()) overdue++; }
            } else {
                switch (i.status()) { case "DONE" -> eDone++; case "NOT_DONE" -> eNot++; case "CANCELED" -> eCanceled++; default -> eSched++; }
            }
            if (!isCanceled && !i.allDay() && i.startTime() != null && i.endTime() != null) hours += Duration.between(i.startTime(), i.endTime()).toMinutes() / 60.0;
        }
        int denominator = done + pending;
        double rate = denominator == 0 ? 0 : BigDecimal.valueOf(done * 100.0 / denominator).setScale(1, RoundingMode.HALF_UP).doubleValue();
        return new ProductivityReport(from, to, done, pending, overdue, canceled, rate, BigDecimal.valueOf(hours).setScale(1, RoundingMode.HALF_UP).doubleValue(), eDone, eNot, eSched, eCanceled);
    }

    // ---------- utilidades ----------

    static BigDecimal sum(List<Entry> entries, java.util.function.Predicate<Entry> filter) {
        return entries.stream().filter(filter).map(Entry::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private Set<UUID> expand(UUID userId, UUID id) {
        categories.findByIdAndUserId(id, userId).orElseThrow(() -> new br.com.lifeflow.common.exception.NotFoundException("Categoria não encontrada."));
        Set<UUID> ids = new HashSet<>(Set.of(id));
        categories.findByUserIdAndParentId(userId, id).forEach(c -> ids.add(c.getId()));
        return ids;
    }

    private static void validatePeriod(LocalDate from, LocalDate to, int maxDays) {
        if (to.isBefore(from) || to.toEpochDay() - from.toEpochDay() > maxDays) {
            throw new BusinessRuleException("Período inválido (máximo de " + maxDays + " dias).", "to");
        }
    }
}
