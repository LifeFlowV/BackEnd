package br.com.lifeflow.transaction;

import br.com.lifeflow.account.Account;
import br.com.lifeflow.account.AccountRepository;
import br.com.lifeflow.category.Category;
import br.com.lifeflow.category.CategoryRepository;
import br.com.lifeflow.card.CardService;
import br.com.lifeflow.category.CategoryType;
import br.com.lifeflow.common.exception.BusinessRuleException;
import br.com.lifeflow.common.exception.NotFoundException;
import br.com.lifeflow.common.money.MoneyRules;
import br.com.lifeflow.common.web.PageResponse;
import br.com.lifeflow.debt.DebtService;
import br.com.lifeflow.paymentmethod.PaymentMethod;
import br.com.lifeflow.paymentmethod.PaymentMethodKind;
import br.com.lifeflow.paymentmethod.PaymentMethodRepository;
import br.com.lifeflow.tag.Tag;
import br.com.lifeflow.tag.TagRepository;
import br.com.lifeflow.transaction.dto.*;
import jakarta.persistence.criteria.Predicate;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.*;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Regras (ADR-003/009): receita e despesa nascem PLANEJADAS ou LIQUIDADAS; só as liquidadas movimentam o saldo.
 * Liquidada não volta a planejada nem é excluída: desfaz-se com ESTORNO (contrapartida vinculada). O estorno de um
 * pagamento gerado (dívida, fatura ou conta recorrente) também reabre a obrigação. Transferências são
 * dois lançamentos ligados por transfer_group_id e nunca contam como receita/despesa.
 */
@Service
public class TransactionService {

    private final FinancialTransactionRepository txs;
    private final AccountRepository accounts;
    private final CategoryRepository categories;
    private final PaymentMethodRepository methods;
    private final TagRepository tags;
    private final DebtService debts;
    private final CardService cardPayments;
    private final Clock clock;

    public TransactionService(FinancialTransactionRepository txs, AccountRepository accounts, CategoryRepository categories,
                              PaymentMethodRepository methods, TagRepository tags, DebtService debts, CardService cardPayments,
                              Clock clock) {
        this.txs = txs;
        this.accounts = accounts;
        this.categories = categories;
        this.methods = methods;
        this.tags = tags;
        this.debts = debts;
        this.cardPayments = cardPayments;
        this.clock = clock;
    }

    // ---------- consulta ----------

    @Transactional(readOnly = true)
    public PageResponse<TransactionResponse> list(UUID userId, TransactionFilter filter, Pageable pageable) {
        LocalDate today = today();
        return PageResponse.of(txs.findAll(spec(userId, filter), pageable), t -> TransactionResponse.from(t, today));
    }

    @Transactional(readOnly = true)
    public TransactionResponse get(UUID userId, UUID id) {
        return toResponse(find(userId, id));
    }

    @Transactional(readOnly = true)
    public TransactionSummary summary(UUID userId, TransactionFilter filter) {
        List<FinancialTransaction> all = txs.findAll(spec(userId, filter));
        BigDecimal income = sum(all, t -> TransactionRules.isIncome(t) && TransactionRules.isSettled(t));
        BigDecimal expense = sum(all, t -> TransactionRules.isExpense(t) && TransactionRules.isSettled(t));
        BigDecimal plannedIncome = sum(all, t -> TransactionRules.isIncome(t) && TransactionRules.isPlanned(t));
        BigDecimal plannedExpense = sum(all, t -> TransactionRules.isExpense(t) && TransactionRules.isPlanned(t));
        return new TransactionSummary(income, expense, income.subtract(expense), plannedIncome, plannedExpense, all.size());
    }

    private static BigDecimal sum(List<FinancialTransaction> list, java.util.function.Predicate<FinancialTransaction> filter) {
        return list.stream().filter(filter).map(FinancialTransaction::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private Specification<FinancialTransaction> spec(UUID userId, TransactionFilter f) {
        List<UUID> categoryIds = f.categoryId() == null ? null : expandCategory(userId, f.categoryId());
        return (root, query, cb) -> {
            List<Predicate> p = new ArrayList<>();
            p.add(cb.equal(root.get("userId"), userId));
            if (f.from() != null) p.add(cb.greaterThanOrEqualTo(root.<LocalDate>get("competenceDate"), f.from()));
            if (f.to() != null) p.add(cb.lessThanOrEqualTo(root.<LocalDate>get("competenceDate"), f.to()));
            if (categoryIds != null) p.add(root.get("categoryId").in(categoryIds));
            if (f.accountId() != null) p.add(cb.equal(root.get("accountId"), f.accountId()));
            if (f.paymentMethodId() != null) p.add(cb.equal(root.get("paymentMethodId"), f.paymentMethodId()));
            if (f.status() != null) p.add(cb.equal(root.get("status"), f.status()));
            if (f.type() != null) p.add(cb.equal(root.get("type"), f.type()));
            if (f.tagId() != null) p.add(cb.isMember(f.tagId(), root.<Set<UUID>>get("tagIds")));
            if (f.q() != null && !f.q().isBlank()) {
                String like = "%" + f.q().trim().toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
                p.add(cb.like(cb.lower(root.<String>get("description")), like, '\\'));
            }
            return cb.and(p.toArray(new Predicate[0]));
        };
    }

    /** Filtrar por categoria principal inclui as subcategorias. */
    private List<UUID> expandCategory(UUID userId, UUID categoryId) {
        Category category = categories.findByIdAndUserId(categoryId, userId).orElseThrow(() -> new NotFoundException("Categoria não encontrada."));
        List<UUID> ids = new ArrayList<>(List.of(category.getId()));
        categories.findByUserIdAndParentId(userId, categoryId).forEach(c -> ids.add(c.getId()));
        return ids;
    }

    // ---------- receita / despesa ----------

    @Transactional
    public TransactionResponse create(UUID userId, TransactionRequest req) {
        if (req.type() != TransactionType.INCOME && req.type() != TransactionType.EXPENSE) {
            throw new BusinessRuleException("Para transferir entre contas use a rota de transferências.", "type");
        }
        Account account = requireAccount(userId, req.accountId(), true);
        FinancialTransaction tx = new FinancialTransaction(userId, req.type(), req.description().trim(),
                MoneyRules.round(req.amount()), req.competenceDate(), account.getId());
        applyOptional(userId, tx, req);
        if (req.settled()) {
            tx.settle(settlementDate(account, req.settledDate()));
        } else {
            tx.planned(req.dueDate() != null ? req.dueDate() : req.competenceDate());
        }
        return toResponse(txs.saveAndFlush(tx));
    }

    @Transactional
    public TransactionResponse update(UUID userId, UUID id, TransactionRequest req) {
        FinancialTransaction tx = find(userId, id);
        if (!TransactionRules.isEditable(tx)) {
            throw new BusinessRuleException("Esta transação não pode ser editada (gerada pelo sistema, estornada ou cancelada).");
        }
        if (req.type() != tx.getType()) {
            throw new BusinessRuleException("O tipo da transação não pode ser alterado.", "type");
        }
        Account account = requireAccount(userId, req.accountId(), !req.accountId().equals(tx.getAccountId()));
        tx.edit(req.description().trim(), MoneyRules.round(req.amount()), req.competenceDate(), account.getId(), null, null, null);
        applyOptional(userId, tx, req);

        if (tx.getStatus() == TransactionStatus.SETTLED) {
            if (!req.settled()) {
                throw new BusinessRuleException("Uma transação liquidada não volta a ser planejada. Use o estorno.", "settled");
            }
            tx.settle(settlementDate(account, req.settledDate() != null ? req.settledDate() : tx.getSettledDate()));
        } else if (req.settled()) {
            tx.settle(settlementDate(account, req.settledDate()));
        } else {
            tx.setDueDate(req.dueDate() != null ? req.dueDate() : req.competenceDate());
        }
        return toResponse(txs.saveAndFlush(tx));
    }

    @Transactional
    public TransactionResponse settle(UUID userId, UUID id, LocalDate date) {
        FinancialTransaction tx = find(userId, id);
        if (!TransactionRules.isEditable(tx) || tx.getStatus() != TransactionStatus.PLANNED) {
            throw new BusinessRuleException("Somente transações planejadas podem ser liquidadas.");
        }
        Account account = accounts.findByIdAndUserId(tx.getAccountId(), userId).orElseThrow(() -> new NotFoundException("Conta não encontrada."));
        tx.settle(settlementDate(account, date));
        return toResponse(txs.saveAndFlush(tx));
    }

    @Transactional
    public TransactionResponse cancel(UUID userId, UUID id) {
        FinancialTransaction tx = find(userId, id);
        if (!TransactionRules.isEditable(tx) || tx.getStatus() != TransactionStatus.PLANNED) {
            throw new BusinessRuleException("Somente transações planejadas podem ser canceladas.");
        }
        tx.cancel();
        return toResponse(txs.saveAndFlush(tx));
    }

    @Transactional
    public void delete(UUID userId, UUID id) {
        FinancialTransaction tx = find(userId, id);
        boolean manual = tx.getSourceType() == null && tx.getTransferGroupId() == null && tx.getReversalOfId() == null && !tx.isReversed();
        if (!manual || tx.getStatus() == TransactionStatus.SETTLED) {
            throw new BusinessRuleException("Somente transações planejadas ou canceladas podem ser excluídas. Para desfazer uma liquidada, use o estorno.");
        }
        txs.delete(tx);
    }

    // ---------- transferência ----------

    @Transactional
    public TransferResponse transfer(UUID userId, TransferRequest req) {
        if (req.fromAccountId().equals(req.toAccountId())) {
            throw new BusinessRuleException("Escolha contas de origem e destino diferentes.", "toAccountId");
        }
        Account from = requireAccount(userId, req.fromAccountId(), true);
        Account to = requireAccount(userId, req.toAccountId(), true);
        LocalDate date = req.date() != null ? req.date() : today();
        assertSettleDate(from, date);
        assertSettleDate(to, date);

        BigDecimal amount = MoneyRules.round(req.amount());
        String custom = req.description() == null || req.description().isBlank() ? null : req.description().trim();
        UUID group = UUID.randomUUID();
        FinancialTransaction out = new FinancialTransaction(userId, TransactionType.TRANSFER_OUT,
                custom != null ? custom : "Transferência para " + to.getName(), amount, date, from.getId());
        FinancialTransaction in = new FinancialTransaction(userId, TransactionType.TRANSFER_IN,
                custom != null ? custom : "Transferência de " + from.getName(), amount, date, to.getId());
        for (FinancialTransaction leg : List.of(out, in)) {
            leg.transfer(group);
            leg.setNotes(req.notes() == null || req.notes().isBlank() ? null : req.notes().trim());
            leg.settle(date);
        }
        txs.saveAll(List.of(out, in));
        txs.flush();
        return new TransferResponse(group, toResponse(out), toResponse(in));
    }

    // ---------- estorno ----------

    @Transactional
    public TransactionResponse reverse(UUID userId, UUID id, LocalDate requestedDate) {
        FinancialTransaction original = find(userId, id);
        if (original.getStatus() != TransactionStatus.SETTLED || original.isReversed() || original.getReversalOfId() != null) {
            throw new BusinessRuleException("Esta transação não pode ser estornada.");
        }
        // Desfazer um pagamento marcado por engano: sem data informada, a contrapartida fica no dia do pagamento,
        // para o saldo de cada dia ficar como se ele não tivesse sido marcado.
        LocalDate date = requestedDate != null ? requestedDate
                : original.getSourceType() != null ? original.getSettledDate() : today();
        if (date.isAfter(today()) || date.isBefore(original.getSettledDate())) {
            throw new BusinessRuleException("A data do estorno deve estar entre a liquidação e hoje.", "date");
        }

        if (original.getTransferGroupId() != null) {
            txs.lockTransferGroup(userId, original.getTransferGroupId());
            List<FinancialTransaction> legs = txs.findByUserIdAndTransferGroupId(userId, original.getTransferGroupId());
            UUID newGroup = UUID.randomUUID();
            FinancialTransaction answer = null;
            for (FinancialTransaction leg : legs) {
                if (leg.isReversed() || leg.getStatus() != TransactionStatus.SETTLED) {
                    throw new BusinessRuleException("Esta transferência já foi estornada.");
                }
                TransactionType counterType = leg.getType() == TransactionType.TRANSFER_OUT ? TransactionType.TRANSFER_IN : TransactionType.TRANSFER_OUT;
                FinancialTransaction counter = new FinancialTransaction(userId, counterType, reversalDescription(leg),
                        leg.getAmount(), date, leg.getAccountId());
                counter.transfer(newGroup);
                counter.reversalOf(leg.getId());
                counter.settle(date);
                leg.markReversed();
                txs.save(counter);
                if (leg.getId().equals(original.getId())) answer = counter;
            }
            txs.flush();
            return toResponse(Objects.requireNonNull(answer));
        }

        if (original.getSourceType() != null) reopenObligation(userId, original);
        TransactionType counterType = original.getType() == TransactionType.INCOME ? TransactionType.EXPENSE : TransactionType.INCOME;
        return toResponse(txs.saveAndFlush(counter(original, counterType, date)));
    }

    /** O pagamento deixou de valer: a parcela, a fatura ou a data da conta recorrente volta a ficar em aberto. */
    private void reopenObligation(UUID userId, FinancialTransaction original) {
        switch (original.getSourceType()) {
            case DEBT_PAYMENT -> debts.undoPayment(userId, original.getSourceId());
            case INVOICE_PAYMENT -> cardPayments.undoPayment(userId, original.getSourceId());
            case RECURRING -> txs.releaseOccurrence(original.getId());
        }
        original.importedFrom(null);
    }

    /**
     * Estorno de quem desfaz uma importação de extrato. Vale também para o pagamento de conta recorrente, que a tela não
     * deixa estornar. A contrapartida leva a data da liquidação original, para o saldo de cada dia ficar como se o
     * arquivo errado não tivesse entrado.
     */
    @Transactional
    public void reverseImported(FinancialTransaction original) {
        TransactionType counterType = original.getType() == TransactionType.INCOME ? TransactionType.EXPENSE : TransactionType.INCOME;
        txs.save(counter(original, counterType, original.getSettledDate()));
    }

    /** Monta a contrapartida liquidada e marca a original como estornada. */
    private static FinancialTransaction counter(FinancialTransaction original, TransactionType type, LocalDate date) {
        FinancialTransaction counter = new FinancialTransaction(original.getUserId(), type, reversalDescription(original),
                original.getAmount(), date, original.getAccountId());
        counter.setCategoryId(original.getCategoryId());
        counter.setPaymentMethodId(original.getPaymentMethodId());
        counter.reversalOf(original.getId());
        counter.settle(date);
        original.markReversed();
        return counter;
    }

    /** "Estorno: ..." cortado no tamanho da coluna (descrições de extrato costumam ser longas). */
    private static String reversalDescription(FinancialTransaction original) {
        String text = "Estorno: " + original.getDescription();
        return text.length() > 120 ? text.substring(0, 120).trim() : text;
    }

    // ---------- validações ----------

    private void applyOptional(UUID userId, FinancialTransaction tx, TransactionRequest req) {
        tx.setCategoryId(validCategory(userId, req.categoryId(), req.type()));
        tx.setPaymentMethodId(validMethod(userId, req.paymentMethodId()));
        tx.setNotes(req.notes() == null || req.notes().isBlank() ? null : req.notes().trim());
        tx.setTagIds(validTags(userId, req.tagIds()));
    }

    private Account requireAccount(UUID userId, UUID id, boolean mustBeActive) {
        Account account = accounts.findByIdAndUserId(id, userId).orElseThrow(() -> new NotFoundException("Conta não encontrada."));
        if (mustBeActive && account.isArchived()) {
            throw new BusinessRuleException("A conta está arquivada. Reative-a para lançar movimentações.", "accountId");
        }
        return account;
    }

    private UUID validCategory(UUID userId, UUID id, TransactionType type) {
        if (id == null) return null;
        Category category = categories.findByIdAndUserId(id, userId).orElseThrow(() -> new NotFoundException("Categoria não encontrada."));
        if (!category.isActive()) {
            throw new BusinessRuleException("A categoria está inativa.", "categoryId");
        }
        CategoryType allowed = category.getType();
        boolean compatible = allowed == CategoryType.BOTH
                || (type == TransactionType.INCOME && allowed == CategoryType.INCOME)
                || (type == TransactionType.EXPENSE && allowed == CategoryType.EXPENSE);
        if (!compatible) {
            throw new BusinessRuleException("Esta categoria não pode ser usada em " + (type == TransactionType.INCOME ? "receitas." : "despesas."), "categoryId");
        }
        return category.getId();
    }

    private UUID validMethod(UUID userId, UUID id) {
        if (id == null) return null;
        PaymentMethod method = methods.findByIdAndUserId(id, userId).orElseThrow(() -> new NotFoundException("Forma de pagamento não encontrada."));
        if (!method.isActive()) {
            throw new BusinessRuleException("A forma de pagamento está inativa.", "paymentMethodId");
        }
        if (method.getKind() == PaymentMethodKind.CREDIT_CARD) {
            throw new BusinessRuleException("Compras no cartão de crédito são registradas no módulo Cartões.", "paymentMethodId");
        }
        return method.getId();
    }

    private Set<UUID> validTags(UUID userId, Set<UUID> ids) {
        if (ids == null || ids.isEmpty()) return Set.of();
        Set<UUID> valid = new HashSet<>();
        for (Tag tag : tags.findAllById(ids)) {
            if (tag.getUserId().equals(userId)) valid.add(tag.getId());
        }
        if (valid.size() != ids.size()) {
            throw new NotFoundException("Etiqueta não encontrada.");
        }
        return valid;
    }

    private LocalDate settlementDate(Account account, LocalDate requested) {
        LocalDate date = requested != null ? requested : today();
        assertSettleDate(account, date);
        return date;
    }

    private void assertSettleDate(Account account, LocalDate date) {
        if (date.isAfter(today())) {
            throw new BusinessRuleException("A data de liquidação não pode ser futura. Use uma movimentação planejada.", "settledDate");
        }
        if (date.isBefore(account.getOpeningDate())) {
            throw new BusinessRuleException("A data não pode ser anterior ao saldo inicial da conta (" + account.getOpeningDate() + ").", "settledDate");
        }
    }

    private FinancialTransaction find(UUID userId, UUID id) {
        return txs.findByIdAndUserId(id, userId).orElseThrow(() -> new NotFoundException("Transação não encontrada."));
    }

    private TransactionResponse toResponse(FinancialTransaction t) {
        return TransactionResponse.from(t, today());
    }

    private LocalDate today() {
        return LocalDate.now(clock);
    }
}
