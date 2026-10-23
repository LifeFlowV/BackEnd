package br.com.lifeflow.recurring;

import br.com.lifeflow.common.entity.UserOwnedEntity;
import br.com.lifeflow.transaction.TransactionType;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.util.UUID;

/** Obrigação/receita recorrente (internet todo dia 10, salário no último dia útil). Gera previsões, não pagamentos. */
@Entity
@Table(name = "recurring_template")
public class RecurringTemplate extends UserOwnedEntity {

    @Column(nullable = false, length = 120) private String description;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 10, updatable = false) private TransactionType type;
    @Column(nullable = false, precision = 15, scale = 2) private BigDecimal amount;
    @Column(name = "account_id", nullable = false) private UUID accountId;
    @Column(name = "category_id") private UUID categoryId;
    @Column(name = "payment_method_id") private UUID paymentMethodId;
    @Column(name = "recurrence_rule_id", nullable = false, updatable = false) private UUID recurrenceRuleId;
    @Column(nullable = false) private boolean active = true;
    @Column(length = 500) private String notes;

    protected RecurringTemplate() { }

    public RecurringTemplate(UUID userId, TransactionType type, UUID recurrenceRuleId) {
        super(userId);
        this.type = type;
        this.recurrenceRuleId = recurrenceRuleId;
    }

    public void fill(String description, BigDecimal amount, UUID accountId, UUID categoryId, UUID paymentMethodId, String notes) {
        this.description = description;
        this.amount = amount;
        this.accountId = accountId;
        this.categoryId = categoryId;
        this.paymentMethodId = paymentMethodId;
        this.notes = notes;
    }

    public String getDescription() { return description; }
    public TransactionType getType() { return type; }
    public BigDecimal getAmount() { return amount; }
    public UUID getAccountId() { return accountId; }
    public UUID getCategoryId() { return categoryId; }
    public UUID getPaymentMethodId() { return paymentMethodId; }
    public UUID getRecurrenceRuleId() { return recurrenceRuleId; }
    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }
    public String getNotes() { return notes; }
}
