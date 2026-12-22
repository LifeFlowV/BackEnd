package br.com.lifeflow.recurring;

import br.com.lifeflow.account.Account;
import br.com.lifeflow.account.AccountRepository;
import br.com.lifeflow.category.Category;
import br.com.lifeflow.category.CategoryRepository;
import br.com.lifeflow.category.CategoryType;
import br.com.lifeflow.common.exception.BusinessRuleException;
import br.com.lifeflow.common.exception.ConflictException;
import br.com.lifeflow.common.exception.NotFoundException;
import br.com.lifeflow.common.money.MoneyRules;
import br.com.lifeflow.paymentmethod.PaymentMethod;
import br.com.lifeflow.paymentmethod.PaymentMethodKind;
import br.com.lifeflow.paymentmethod.PaymentMethodRepository;
import br.com.lifeflow.recurrence.RecurrenceRule;
import br.com.lifeflow.recurrence.RecurrenceService;
import br.com.lifeflow.recurring.dto.RecurringDtos.*;
import br.com.lifeflow.transaction.*;
import java.time.Clock;
import java.time.LocalDate;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Obrigações recorrentes: as ocorrências são CALCULADAS (previsão) e só viram transação quando liquidadas.
 * Cada ocorrência vira no máximo uma transação (índice único + verificação), então não há pagamento duplicado.
 */
@Service
public class RecurringService {

    private final RecurringTemplateRepository templates;
    private final RecurrenceService recurrence;
    private final AccountRepository accounts;
    private final CategoryRepository categories;
    private final PaymentMethodRepository methods;
    private final FinancialTransactionRepository txs;
    private final Clock clock;

    public RecurringService(RecurringTemplateRepository templates, RecurrenceService recurrence, AccountRepository accounts,
                            CategoryRepository categories, PaymentMethodRepository methods, FinancialTransactionRepository txs, Clock clock) {
        this.templates = templates;
        this.recurrence = recurrence;
        this.accounts = accounts;
        this.categories = categories;
        this.methods = methods;
        this.txs = txs;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<RecurringResponse> list(UUID userId) {
        return templates.findByUserId(userId).stream().sorted(Comparator.comparing(RecurringTemplate::getDescription, String.CASE_INSENSITIVE_ORDER))
                .map(this::toResponse).toList();
    }

    @Transactional
    public RecurringResponse create(UUID userId, RecurringRequest req) {
        if (req.type() != TransactionType.INCOME && req.type() != TransactionType.EXPENSE) {
            throw new BusinessRuleException("O tipo deve ser receita ou despesa.", "type");
        }
        validate(userId, req);
        RecurrenceRule rule = recurrence.create(userId, req.recurrence(), req.startDate());
        RecurringTemplate t = new RecurringTemplate(userId, req.type(), rule.getId());
        t.fill(req.description().trim(), MoneyRules.round(req.amount()), req.accountId(), req.categoryId(), req.paymentMethodId(), blank(req.notes()));
        return toResponse(templates.saveAndFlush(t));
    }

    @Transactional
    public RecurringResponse update(UUID userId, UUID id, RecurringRequest req) {
        RecurringTemplate t = find(userId, id);
        if (req.type() != t.getType()) throw new BusinessRuleException("O tipo não pode ser alterado.", "type");
        validate(userId, req);
        t.fill(req.description().trim(), MoneyRules.round(req.amount()), req.accountId(), req.categoryId(), req.paymentMethodId(), blank(req.notes()));
        recurrence.apply(recurrence.require(userId, t.getRecurrenceRuleId()), req.recurrence(), req.startDate());
        return toResponse(templates.saveAndFlush(t));
    }

    @Transactional
    public RecurringResponse setActive(UUID userId, UUID id, boolean active) {
        RecurringTemplate t = find(userId, id);
        t.setActive(active);
        return toResponse(templates.saveAndFlush(t));
    }

    /** Encerra a série hoje. As ocorrências já liquidadas (transações) permanecem no histórico. */
    @Transactional
    public void delete(UUID userId, UUID id) {
        RecurringTemplate t = find(userId, id);
        RecurrenceRule rule = recurrence.require(userId, t.getRecurrenceRuleId());
        boolean hasHistory = !txs.findByUserIdAndSourceTypeAndSourceId(userId, SourceType.RECURRING, id).isEmpty();
        if (hasHistory) {
            recurrence.endBefore(rule, LocalDate.now(clock));
            t.setActive(false);
            templates.save(t);
        } else {
            templates.delete(t);
            templates.flush();
            recurrence.delete(rule);
        }
    }

    @Transactional(readOnly = true)
    public List<Occurrence> occurrences(UUID userId, LocalDate from, LocalDate to) {
        List<RecurringTemplate> active = templates.findByUserId(userId).stream().filter(RecurringTemplate::isActive).toList();
        if (active.isEmpty()) return List.of();
        Map<String, FinancialTransaction> settled = txs.findByUserIdAndSourceTypeAndSourceRefBetween(userId, SourceType.RECURRING, from, to).stream()
                .collect(Collectors.toMap(t -> t.getSourceId() + "|" + t.getSourceRef(), Function.identity(), (a, b) -> a));
        List<Occurrence> out = new ArrayList<>();
        for (RecurringTemplate t : active) {
            RecurrenceRule rule = recurrence.require(userId, t.getRecurrenceRuleId());
            for (LocalDate d : recurrence.expand(rule, from, to)) {
                FinancialTransaction tx = settled.get(t.getId() + "|" + d);
                out.add(new Occurrence(t.getId(), t.getDescription(), t.getType(), t.getAmount(), t.getCategoryId(), d, tx != null, tx == null ? null : tx.getId()));
            }
        }
        out.sort(Comparator.comparing(Occurrence::date).thenComparing(Occurrence::description));
        return out;
    }

    /** Liquida uma ocorrência: cria a transação efetiva (uma única vez) e movimenta o saldo. */
    @Transactional
    public Occurrence settle(UUID userId, UUID id, SettleRecurringRequest req) {
        RecurringTemplate t = find(userId, id);
        if (!t.isActive()) throw new BusinessRuleException("A obrigação está inativa.");
        RecurrenceRule rule = recurrence.require(userId, t.getRecurrenceRuleId());
        if (!recurrence.occursOn(rule, req.occurrence())) {
            throw new BusinessRuleException("Esta data não é uma ocorrência da obrigação.", "occurrence");
        }
        if (txs.existsBySourceTypeAndSourceIdAndSourceRef(SourceType.RECURRING, id, req.occurrence())) {
            throw new ConflictException("Esta ocorrência já foi registrada.", "occurrence");
        }
        Account account = accounts.findByIdAndUserId(t.getAccountId(), userId).orElseThrow(() -> new NotFoundException("Conta não encontrada."));
        if (account.isArchived()) throw new BusinessRuleException("A conta da obrigação está arquivada.");
        LocalDate today = LocalDate.now(clock);
        LocalDate date = req.settledDate() != null ? req.settledDate() : today;
        if (date.isAfter(today) || date.isBefore(account.getOpeningDate())) {
            throw new BusinessRuleException("A data deve estar entre o saldo inicial da conta e hoje.", "settledDate");
        }
        FinancialTransaction tx = new FinancialTransaction(userId, t.getType(), t.getDescription(), t.getAmount(), req.occurrence(), account.getId());
        tx.setCategoryId(t.getCategoryId());
        tx.setPaymentMethodId(t.getPaymentMethodId());
        tx.settle(date);
        tx.origin(SourceType.RECURRING, id, req.occurrence());
        txs.saveAndFlush(tx);
        return new Occurrence(id, t.getDescription(), t.getType(), t.getAmount(), t.getCategoryId(), req.occurrence(), true, tx.getId());
    }

    // ---------- internos ----------

    private void validate(UUID userId, RecurringRequest req) {
        Account account = accounts.findByIdAndUserId(req.accountId(), userId).orElseThrow(() -> new NotFoundException("Conta não encontrada."));
        if (account.isArchived()) throw new BusinessRuleException("A conta está arquivada.", "accountId");
        if (req.categoryId() != null) {
            Category c = categories.findByIdAndUserId(req.categoryId(), userId).orElseThrow(() -> new NotFoundException("Categoria não encontrada."));
            boolean ok = c.getType() == CategoryType.BOTH || (req.type() == TransactionType.INCOME ? c.getType() == CategoryType.INCOME : c.getType() == CategoryType.EXPENSE);
            if (!c.isActive() || !ok) throw new BusinessRuleException("Categoria inativa ou incompatível com o tipo.", "categoryId");
        }
        if (req.paymentMethodId() != null) {
            PaymentMethod m = methods.findByIdAndUserId(req.paymentMethodId(), userId).orElseThrow(() -> new NotFoundException("Forma de pagamento não encontrada."));
            if (!m.isActive() || m.getKind() == PaymentMethodKind.CREDIT_CARD) throw new BusinessRuleException("Forma de pagamento inválida.", "paymentMethodId");
        }
    }

    private RecurringTemplate find(UUID userId, UUID id) {
        return templates.findByIdAndUserId(id, userId).orElseThrow(() -> new NotFoundException("Obrigação recorrente não encontrada."));
    }

    private RecurringResponse toResponse(RecurringTemplate t) {
        RecurrenceRule rule = recurrence.require(t.getUserId(), t.getRecurrenceRuleId());
        LocalDate today = LocalDate.now(clock);
        // A próxima que falta pagar: a que já foi paga adiantada não volta a ser oferecida.
        Set<LocalDate> paid = txs.findByUserIdAndSourceTypeAndSourceId(t.getUserId(), SourceType.RECURRING, t.getId()).stream()
                .map(FinancialTransaction::getSourceRef).filter(Objects::nonNull).collect(Collectors.toSet());
        LocalDate next = recurrence.expand(rule, today, today.plusYears(1)).stream().filter(d -> !paid.contains(d)).findFirst().orElse(null);
        return new RecurringResponse(t.getId(), t.getDescription(), t.getType(), t.getAmount(), t.getAccountId(), t.getCategoryId(), t.getPaymentMethodId(),
                t.isActive(), t.getNotes(), recurrence.toResponse(rule), next);
    }

    private static String blank(String v) {
        return v == null || v.isBlank() ? null : v.trim();
    }
}
