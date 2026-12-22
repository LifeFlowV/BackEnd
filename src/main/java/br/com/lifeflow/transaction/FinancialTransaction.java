package br.com.lifeflow.transaction;

import br.com.lifeflow.common.entity.UserOwnedEntity;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import org.hibernate.annotations.BatchSize;

@Entity
@Table(name = "financial_transaction")
public class FinancialTransaction extends UserOwnedEntity {

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 12, updatable = false)
    private TransactionType type;

    @Column(nullable = false, length = 120)
    private String description;

    @Column(nullable = false, precision = 15, scale = 2)
    private BigDecimal amount;

    @Column(name = "competence_date", nullable = false)
    private LocalDate competenceDate;

    @Column(name = "due_date")
    private LocalDate dueDate;

    @Column(name = "settled_date")
    private LocalDate settledDate;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private TransactionStatus status;

    @Column(name = "account_id", nullable = false)
    private UUID accountId;

    @Column(name = "category_id")
    private UUID categoryId;

    @Column(name = "payment_method_id")
    private UUID paymentMethodId;

    @Column(length = 500)
    private String notes;

    @Column(name = "transfer_group_id", updatable = false)
    private UUID transferGroupId;

    @Column(name = "reversal_of_id", updatable = false)
    private UUID reversalOfId;

    @Column(nullable = false)
    private boolean reversed;

    @Enumerated(EnumType.STRING)
    @Column(name = "source_type", length = 20, updatable = false)
    private SourceType sourceType;

    @Column(name = "source_id", updatable = false)
    private UUID sourceId;

    @Column(name = "source_ref", updatable = false)
    private LocalDate sourceRef;

    /** Linha do extrato importado que originou ou confirmou esta transação. */
    @Column(name = "import_ref", length = 120)
    private String importRef;

    @ElementCollection
    @CollectionTable(name = "transaction_tag", joinColumns = @JoinColumn(name = "transaction_id"))
    @Column(name = "tag_id")
    @BatchSize(size = 50)
    private Set<UUID> tagIds = new HashSet<>();

    protected FinancialTransaction() { }

    public FinancialTransaction(UUID userId, TransactionType type, String description, BigDecimal amount,
                                LocalDate competenceDate, UUID accountId) {
        super(userId);
        this.type = type;
        this.description = description;
        this.amount = amount;
        this.competenceDate = competenceDate;
        this.accountId = accountId;
        this.status = TransactionStatus.PLANNED;
    }

    public void planned(LocalDate dueDate) {
        this.status = TransactionStatus.PLANNED;
        this.dueDate = dueDate;
        this.settledDate = null;
    }

    /** A mesma conta, de novo em aberto (usada quando o pagamento é estornado ao desfazer uma importação). */
    public FinancialTransaction openCopy() {
        FinancialTransaction copy = new FinancialTransaction(getUserId(), type, description, amount, competenceDate, accountId);
        copy.categoryId = categoryId;
        copy.paymentMethodId = paymentMethodId;
        copy.notes = notes;
        copy.tagIds.addAll(tagIds);
        copy.planned(dueDate != null ? dueDate : competenceDate);
        return copy;
    }

    public void settle(LocalDate date) {
        this.status = TransactionStatus.SETTLED;
        this.settledDate = date;
    }

    public void cancel() { this.status = TransactionStatus.CANCELED; }

    public void edit(String description, BigDecimal amount, LocalDate competenceDate, UUID accountId, UUID categoryId,
                     UUID paymentMethodId, String notes) {
        this.description = description;
        this.amount = amount;
        this.competenceDate = competenceDate;
        this.accountId = accountId;
        this.categoryId = categoryId;
        this.paymentMethodId = paymentMethodId;
        this.notes = notes;
    }

    public void transfer(UUID groupId) { this.transferGroupId = groupId; }
    public void reversalOf(UUID originalId) { this.reversalOfId = originalId; }
    public void origin(SourceType sourceType, UUID sourceId, LocalDate sourceRef) {
        this.sourceType = sourceType;
        this.sourceId = sourceId;
        this.sourceRef = sourceRef;
    }
    public void importedFrom(String ref) { this.importRef = ref; }
    public void markReversed() { this.reversed = true; }
    public void setDueDate(LocalDate dueDate) { this.dueDate = dueDate; }
    public void setCategoryId(UUID categoryId) { this.categoryId = categoryId; }
    public void setPaymentMethodId(UUID paymentMethodId) { this.paymentMethodId = paymentMethodId; }
    public void setNotes(String notes) { this.notes = notes; }
    public void setTagIds(Set<UUID> ids) {
        this.tagIds.clear();
        this.tagIds.addAll(ids);
    }

    public TransactionType getType() { return type; }
    public String getDescription() { return description; }
    public BigDecimal getAmount() { return amount; }
    public LocalDate getCompetenceDate() { return competenceDate; }
    public LocalDate getDueDate() { return dueDate; }
    public LocalDate getSettledDate() { return settledDate; }
    public TransactionStatus getStatus() { return status; }
    public UUID getAccountId() { return accountId; }
    public UUID getCategoryId() { return categoryId; }
    public UUID getPaymentMethodId() { return paymentMethodId; }
    public String getNotes() { return notes; }
    public UUID getTransferGroupId() { return transferGroupId; }
    public UUID getReversalOfId() { return reversalOfId; }
    public boolean isReversed() { return reversed; }
    public SourceType getSourceType() { return sourceType; }
    public UUID getSourceId() { return sourceId; }
    public LocalDate getSourceRef() { return sourceRef; }
    public String getImportRef() { return importRef; }
    public Set<UUID> getTagIds() { return tagIds; }
}
