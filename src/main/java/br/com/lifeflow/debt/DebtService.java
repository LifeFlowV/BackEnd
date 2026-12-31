package br.com.lifeflow.debt;

import br.com.lifeflow.account.Account;
import br.com.lifeflow.account.AccountRepository;
import br.com.lifeflow.category.Category;
import br.com.lifeflow.category.CategoryRepository;
import br.com.lifeflow.category.CategoryType;
import br.com.lifeflow.common.exception.BusinessRuleException;
import br.com.lifeflow.common.exception.NotFoundException;
import br.com.lifeflow.common.money.MoneyRules;
import br.com.lifeflow.debt.domain.DebtScheduleBuilder;
import br.com.lifeflow.debt.domain.InstallmentStatus;
import br.com.lifeflow.debt.dto.DebtDtos.*;
import br.com.lifeflow.paymentmethod.PaymentMethod;
import br.com.lifeflow.paymentmethod.PaymentMethodKind;
import br.com.lifeflow.paymentmethod.PaymentMethodRepository;
import br.com.lifeflow.transaction.FinancialTransaction;
import br.com.lifeflow.transaction.FinancialTransactionRepository;
import br.com.lifeflow.transaction.SourceType;
import br.com.lifeflow.transaction.TransactionType;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Dívidas: o saldo restante vem das obrigações e pagamentos registrados (principal + juros + ajustes - pagamentos),
 * nunca de uma subtração simplificada. Pagamentos parciais são permitidos; multa/desconto entram como ajuste da parcela.
 * Registrar um pagamento cria o pagamento, a transação de caixa e atualiza tudo na mesma transação de banco.
 */
@Service
public class DebtService {

    private final DebtRepository debts;
    private final DebtInstallmentRepository installments;
    private final DebtPaymentRepository payments;
    private final AccountRepository accounts;
    private final CategoryRepository categories;
    private final PaymentMethodRepository methods;
    private final FinancialTransactionRepository txs;
    private final Clock clock;

    public DebtService(DebtRepository debts, DebtInstallmentRepository installments, DebtPaymentRepository payments,
                       AccountRepository accounts, CategoryRepository categories, PaymentMethodRepository methods,
                       FinancialTransactionRepository txs, Clock clock) {
        this.debts = debts;
        this.installments = installments;
        this.payments = payments;
        this.accounts = accounts;
        this.categories = categories;
        this.methods = methods;
        this.txs = txs;
        this.clock = clock;
    }

    // ---------- CRUD ----------

    @Transactional
    public DebtResponse create(UUID userId, DebtRequest req) {
        UUID categoryId = validCategory(userId, req.categoryId());
        UUID methodId = validMethod(userId, req.paymentMethodId());
        BigDecimal amount = MoneyRules.round(req.originalAmount());
        List<DebtScheduleBuilder.Line> schedule;
        try {
            schedule = DebtScheduleBuilder.build(amount, req.installments(), req.interestRate(), req.firstDueDate());
        } catch (IllegalArgumentException e) {
            throw new BusinessRuleException(e.getMessage(), "interestRate");
        }
        Debt debt = debts.saveAndFlush(new Debt(userId, req.name().trim(), req.creditor().trim(), categoryId, clean(req.description()),
                amount, req.contractDate(), req.firstDueDate(), req.installments(), req.interestRate(), req.penaltyRate(), methodId, clean(req.notes())));
        for (DebtScheduleBuilder.Line line : schedule) {
            installments.save(new DebtInstallmentEntity(userId, debt.getId(), line.number(), line.principal(), line.interest(), line.dueDate()));
        }
        installments.flush();
        return get(userId, debt.getId());
    }

    @Transactional(readOnly = true)
    public List<DebtResponse> list(UUID userId) {
        List<Debt> all = debts.findByUserId(userId);
        Loaded loaded = load(userId, all.stream().map(Debt::getId).toList());
        return all.stream().sorted(Comparator.comparing(Debt::getName, String.CASE_INSENSITIVE_ORDER))
                .map(d -> response(d, loaded, false)).toList();
    }

    @Transactional(readOnly = true)
    public DebtResponse get(UUID userId, UUID id) {
        Debt debt = requireDebt(userId, id);
        return response(debt, load(userId, List.of(id)), true);
    }

    @Transactional
    public DebtResponse update(UUID userId, UUID id, DebtUpdateRequest req) {
        Debt debt = requireDebt(userId, id);
        debt.edit(req.name().trim(), req.creditor().trim(), validCategory(userId, req.categoryId()), clean(req.description()),
                req.penaltyRate(), validMethod(userId, req.paymentMethodId()), clean(req.notes()));
        debts.saveAndFlush(debt);
        return get(userId, id);
    }

    @Transactional
    public void delete(UUID userId, UUID id) {
        Debt debt = requireDebt(userId, id);
        List<DebtInstallmentEntity> parts = installments.findByDebtIdOrderByNumberAsc(id);
        if (!parts.isEmpty() && payments.existsByInstallmentIdIn(parts.stream().map(DebtInstallmentEntity::getId).toList())) {
            throw new BusinessRuleException("Não é possível excluir uma dívida que já tem pagamentos registrados.");
        }
        installments.deleteAll(parts);
        installments.flush();
        debts.delete(debt);
    }

    // ---------- pagamento ----------

    @Transactional
    public DebtResponse pay(UUID userId, UUID installmentId, PayInstallmentRequest req) {
        DebtInstallmentEntity inst = installments.findForUpdate(installmentId, userId)
                .orElseThrow(() -> new NotFoundException("Parcela não encontrada."));
        Debt debt = requireDebt(userId, inst.getDebtId());
        BigDecimal alreadyPaid = payments.findByInstallmentId(installmentId).stream().map(DebtPayment::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal lateFee = req.lateFee() == null ? BigDecimal.ZERO : MoneyRules.round(req.lateFee());
        BigDecimal discount = req.discount() == null ? BigDecimal.ZERO : MoneyRules.round(req.discount());
        if (lateFee.signum() > 0 || discount.signum() > 0) {
            inst.setAdjustment(inst.getAdjustment().add(lateFee).subtract(discount));
            installments.saveAndFlush(inst);
        }
        BigDecimal remaining = inst.totalDue().subtract(alreadyPaid);
        if (remaining.signum() <= 0) {
            throw new BusinessRuleException("Esta parcela já está quitada.");
        }
        BigDecimal amount = MoneyRules.round(req.amount());
        if (amount.compareTo(remaining) > 0) {
            throw new BusinessRuleException("O valor excede o que falta pagar da parcela (" + remaining.toPlainString() + ").", "amount");
        }
        Account account = accounts.findByIdAndUserId(req.accountId(), userId).orElseThrow(() -> new NotFoundException("Conta não encontrada."));
        if (account.isArchived()) {
            throw new BusinessRuleException("A conta está arquivada.", "accountId");
        }
        LocalDate today = LocalDate.now(clock);
        LocalDate date = req.paidDate() != null ? req.paidDate() : today;
        if (date.isAfter(today) || date.isBefore(account.getOpeningDate())) {
            throw new BusinessRuleException("A data do pagamento deve estar entre o saldo inicial da conta e hoje.", "paidDate");
        }

        DebtPayment payment = payments.saveAndFlush(new DebtPayment(userId, installmentId, amount, date, account.getId(), clean(req.notes())));
        FinancialTransaction tx = new FinancialTransaction(userId, TransactionType.EXPENSE,
                "Dívida " + debt.getName() + " — parcela " + inst.getNumber() + "/" + debt.getInstallmentsCount(), amount, date, account.getId());
        tx.setCategoryId(debt.getCategoryId());
        tx.setPaymentMethodId(debt.getPaymentMethodId());
        tx.settle(date);
        tx.origin(SourceType.DEBT_PAYMENT, payment.getId(), null);
        txs.saveAndFlush(tx);
        payment.setTransactionId(tx.getId());
        payments.save(payment);
        return get(userId, debt.getId());
    }

    /**
     * Apaga o registro de um pagamento marcado por engano; a parcela volta a dever o que devia. Quem chama estorna o
     * lançamento. Sem nenhum pagamento restante, multa e desconto lançados junto com eles também saem.
     */
    @Transactional
    public void undoPayment(UUID userId, UUID paymentId) {
        DebtPayment payment = payments.findById(paymentId).filter(p -> p.getUserId().equals(userId))
                .orElseThrow(() -> new NotFoundException("Pagamento não encontrado."));
        DebtInstallmentEntity inst = installments.findForUpdate(payment.getInstallmentId(), userId)
                .orElseThrow(() -> new NotFoundException("Parcela não encontrada."));
        payments.delete(payment);
        payments.flush();
        if (payments.findByInstallmentId(inst.getId()).isEmpty()) {
            inst.setAdjustment(BigDecimal.ZERO.setScale(2));
            installments.saveAndFlush(inst);
        }
    }

    // ---------- indicadores ----------

    @Transactional(readOnly = true)
    public DebtSummary summary(UUID userId, int forecastMonths) {
        List<Debt> all = debts.findByUserId(userId);
        Loaded loaded = load(userId, all.stream().map(Debt::getId).toList());
        LocalDate today = LocalDate.now(clock);

        BigDecimal original = all.stream().map(Debt::getOriginalAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal due = BigDecimal.ZERO, paid = BigDecimal.ZERO, overdueAmount = BigDecimal.ZERO;
        int remainingParts = 0, overdueParts = 0, active = 0;
        List<InstallmentView> open = new ArrayList<>();

        for (Debt d : all) {
            boolean hasOpen = false;
            for (DebtInstallmentEntity i : loaded.byDebt.getOrDefault(d.getId(), List.of())) {
                BigDecimal p = loaded.paid.getOrDefault(i.getId(), BigDecimal.ZERO);
                InstallmentStatus st = InstallmentStatus.of(i.totalDue(), p, i.getDueDate(), today);
                due = due.add(i.totalDue());
                paid = paid.add(p);
                if (st != InstallmentStatus.PAID) {
                    hasOpen = true;
                    remainingParts++;
                    open.add(view(d, i, p, st));
                    if (st == InstallmentStatus.OVERDUE) {
                        overdueParts++;
                        overdueAmount = overdueAmount.add(i.totalDue().subtract(p));
                    }
                }
            }
            if (hasOpen) active++;
        }
        open.sort(Comparator.comparing(InstallmentView::dueDate));

        return new DebtSummary(original, due, paid, due.subtract(paid), active, remainingParts, overdueParts, overdueAmount,
                open.stream().limit(5).toList(), forecast(userId, all, loaded, YearMonth.from(today), forecastMonths));
    }

    /** Previsto (o que falta pagar, por mês de vencimento) e pago (por data de pagamento), mês a mês. */
    private List<MonthForecast> forecast(UUID userId, List<Debt> all, Loaded loaded, YearMonth start, int months) {
        Map<YearMonth, BigDecimal> planned = new HashMap<>();
        Map<YearMonth, BigDecimal> paidByMonth = new HashMap<>();
        for (Debt d : all) {
            for (DebtInstallmentEntity i : loaded.byDebt.getOrDefault(d.getId(), List.of())) {
                BigDecimal remaining = i.totalDue().subtract(loaded.paid.getOrDefault(i.getId(), BigDecimal.ZERO));
                if (remaining.signum() > 0) planned.merge(YearMonth.from(i.getDueDate()), remaining, BigDecimal::add);
            }
        }
        loaded.paymentList.forEach(p -> paidByMonth.merge(YearMonth.from(p.getPaidDate()), p.getAmount(), BigDecimal::add));
        List<MonthForecast> result = new ArrayList<>();
        for (int k = 0; k < months; k++) {
            YearMonth m = start.plusMonths(k);
            // o que venceu antes do mês inicial e segue em aberto entra no primeiro mês (atrasado)
            BigDecimal value = planned.getOrDefault(m, BigDecimal.ZERO);
            if (k == 0) {
                for (Map.Entry<YearMonth, BigDecimal> e : planned.entrySet()) {
                    if (e.getKey().isBefore(start)) value = value.add(e.getValue());
                }
            }
            result.add(new MonthForecast(m.toString(), value, paidByMonth.getOrDefault(m, BigDecimal.ZERO)));
        }
        return result;
    }

    /** Saldo devedor total em uma data: o devido nas dívidas já contratadas menos o que foi pago até então. */
    @Transactional(readOnly = true)
    public BigDecimal remainingAt(UUID userId, LocalDate asOf) {
        List<Debt> all = debts.findByUserId(userId).stream().filter(d -> !d.getContractDate().isAfter(asOf)).toList();
        Loaded loaded = load(userId, all.stream().map(Debt::getId).toList());
        BigDecimal due = BigDecimal.ZERO;
        for (Debt d : all) {
            for (DebtInstallmentEntity i : loaded.byDebt.getOrDefault(d.getId(), List.of())) due = due.add(i.totalDue());
        }
        BigDecimal paid = loaded.paymentList.stream().filter(p -> !p.getPaidDate().isAfter(asOf)).map(DebtPayment::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        return due.subtract(paid).max(BigDecimal.ZERO);
    }

    /** Parcelas com vencimento no intervalo (visão mensal/anual e calendário). */
    @Transactional(readOnly = true)
    public List<InstallmentView> installmentsBetween(UUID userId, LocalDate from, LocalDate to) {
        List<DebtInstallmentEntity> parts = installments.findByUserIdAndDueDateBetween(userId, from, to);
        Map<UUID, Debt> debtById = debts.findByUserId(userId).stream().collect(Collectors.toMap(Debt::getId, Function.identity()));
        Map<UUID, BigDecimal> paid = paidMap(parts.stream().map(DebtInstallmentEntity::getId).toList());
        LocalDate today = LocalDate.now(clock);
        return parts.stream().map(i -> {
            BigDecimal p = paid.getOrDefault(i.getId(), BigDecimal.ZERO);
            return view(debtById.get(i.getDebtId()), i, p, InstallmentStatus.of(i.totalDue(), p, i.getDueDate(), today));
        }).sorted(Comparator.comparing(InstallmentView::dueDate).thenComparing(InstallmentView::debtName)).toList();
    }

    // ---------- montagem ----------

    private record Loaded(Map<UUID, List<DebtInstallmentEntity>> byDebt, Map<UUID, BigDecimal> paid, List<DebtPayment> paymentList,
                          Map<UUID, LocalDate> lastPayment) { }

    private Loaded load(UUID userId, Collection<UUID> debtIds) {
        List<DebtInstallmentEntity> parts = debtIds.isEmpty() ? List.of() : installments.findByDebtIdIn(debtIds);
        List<DebtPayment> pays = parts.isEmpty() ? List.of() : payments.findByInstallmentIdIn(parts.stream().map(DebtInstallmentEntity::getId).toList());
        Map<UUID, BigDecimal> paid = new HashMap<>();
        Map<UUID, LocalDate> last = new HashMap<>();
        pays.forEach(p -> {
            paid.merge(p.getInstallmentId(), p.getAmount(), BigDecimal::add);
            last.merge(p.getInstallmentId(), p.getPaidDate(), (a, b) -> a.isAfter(b) ? a : b);
        });
        Map<UUID, List<DebtInstallmentEntity>> byDebt = parts.stream()
                .sorted(Comparator.comparingInt(DebtInstallmentEntity::getNumber)).collect(Collectors.groupingBy(DebtInstallmentEntity::getDebtId));
        return new Loaded(byDebt, paid, pays, last);
    }

    private Map<UUID, BigDecimal> paidMap(Collection<UUID> installmentIds) {
        Map<UUID, BigDecimal> paid = new HashMap<>();
        if (!installmentIds.isEmpty()) payments.findByInstallmentIdIn(installmentIds).forEach(p -> paid.merge(p.getInstallmentId(), p.getAmount(), BigDecimal::add));
        return paid;
    }

    private DebtResponse response(Debt d, Loaded loaded, boolean withInstallments) {
        LocalDate today = LocalDate.now(clock);
        List<DebtInstallmentEntity> parts = loaded.byDebt.getOrDefault(d.getId(), List.of());
        BigDecimal due = BigDecimal.ZERO, paid = BigDecimal.ZERO;
        int paidCount = 0;
        boolean overdue = false;
        LocalDate next = null;
        List<InstallmentResponse> lines = new ArrayList<>();
        for (DebtInstallmentEntity i : parts) {
            BigDecimal p = loaded.paid.getOrDefault(i.getId(), BigDecimal.ZERO);
            InstallmentStatus st = InstallmentStatus.of(i.totalDue(), p, i.getDueDate(), today);
            due = due.add(i.totalDue());
            paid = paid.add(p);
            if (st == InstallmentStatus.PAID) paidCount++;
            else if (next == null || i.getDueDate().isBefore(next)) next = i.getDueDate();
            if (st == InstallmentStatus.OVERDUE) overdue = true;
            BigDecimal remaining = i.totalDue().subtract(p).max(BigDecimal.ZERO);
            // Multa já lançada não é sugerida outra vez: cobraria multa sobre a multa no pagamento seguinte.
            BigDecimal penalty = (st == InstallmentStatus.OVERDUE && d.getPenaltyRate() != null && i.getAdjustment().signum() <= 0)
                    ? MoneyRules.round(remaining.multiply(d.getPenaltyRate()).divide(BigDecimal.valueOf(100), 6, RoundingMode.HALF_UP)) : BigDecimal.ZERO.setScale(2);
            lines.add(new InstallmentResponse(i.getId(), i.getNumber(), i.getPrincipal(), i.getInterest(), i.getAdjustment(), i.totalDue(), p,
                    remaining, i.getDueDate(), st, loaded.lastPayment.get(i.getId()), penalty));
        }
        DebtStatus status = paidCount == parts.size() && !parts.isEmpty() ? DebtStatus.PAID : overdue ? DebtStatus.OVERDUE : DebtStatus.ACTIVE;
        return new DebtResponse(d.getId(), d.getName(), d.getCreditor(), d.getCategoryId(), d.getDescription(), d.getOriginalAmount(),
                d.getContractDate(), d.getFirstDueDate(), d.getInstallmentsCount(), d.getInterestRate(), d.getPenaltyRate(),
                d.getPaymentMethodId(), d.getNotes(), due, paid, due.subtract(paid), paidCount, parts.size() - paidCount, status, next,
                withInstallments ? lines : List.of());
    }

    private InstallmentView view(Debt d, DebtInstallmentEntity i, BigDecimal paid, InstallmentStatus status) {
        return new InstallmentView(i.getId(), d.getId(), d.getName(), d.getCreditor(), i.getNumber(), d.getInstallmentsCount(), i.getDueDate(),
                i.totalDue(), paid, i.totalDue().subtract(paid).max(BigDecimal.ZERO), status);
    }

    // ---------- validações ----------

    private Debt requireDebt(UUID userId, UUID id) {
        return debts.findByIdAndUserId(id, userId).orElseThrow(() -> new NotFoundException("Dívida não encontrada."));
    }

    private UUID validCategory(UUID userId, UUID id) {
        if (id == null) return null;
        Category category = categories.findByIdAndUserId(id, userId).orElseThrow(() -> new NotFoundException("Categoria não encontrada."));
        if (!category.isActive()) throw new BusinessRuleException("A categoria está inativa.", "categoryId");
        if (category.getType() == CategoryType.INCOME) throw new BusinessRuleException("Esta categoria não pode ser usada em despesas.", "categoryId");
        return category.getId();
    }

    private UUID validMethod(UUID userId, UUID id) {
        if (id == null) return null;
        PaymentMethod method = methods.findByIdAndUserId(id, userId).orElseThrow(() -> new NotFoundException("Forma de pagamento não encontrada."));
        if (!method.isActive()) throw new BusinessRuleException("A forma de pagamento está inativa.", "paymentMethodId");
        if (method.getKind() == PaymentMethodKind.CREDIT_CARD) {
            throw new BusinessRuleException("Dívidas não usam cartão de crédito. Registre a compra em Cartões.", "paymentMethodId");
        }
        return method.getId();
    }

    private static String clean(String v) {
        return v == null || v.isBlank() ? null : v.trim();
    }
}
