package br.com.lifeflow.debt;

import br.com.lifeflow.common.entity.UserOwnedEntity;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "debt")
public class Debt extends UserOwnedEntity {

    @Column(nullable = false, length = 120) private String name;
    @Column(nullable = false, length = 120) private String creditor;
    @Column(name = "category_id") private UUID categoryId;
    @Column(length = 255) private String description;
    @Column(name = "original_amount", nullable = false, precision = 15, scale = 2, updatable = false) private BigDecimal originalAmount;
    @Column(name = "contract_date", nullable = false, updatable = false) private LocalDate contractDate;
    @Column(name = "first_due_date", nullable = false, updatable = false) private LocalDate firstDueDate;
    @Column(name = "installments_count", nullable = false, updatable = false) private int installmentsCount;
    @Column(name = "interest_rate", precision = 8, scale = 4, updatable = false) private BigDecimal interestRate;
    @Column(name = "penalty_rate", precision = 8, scale = 4) private BigDecimal penaltyRate;
    @Column(name = "payment_method_id") private UUID paymentMethodId;
    @Column(length = 500) private String notes;

    protected Debt() { }

    public Debt(UUID userId, String name, String creditor, UUID categoryId, String description, BigDecimal originalAmount,
                LocalDate contractDate, LocalDate firstDueDate, int installmentsCount, BigDecimal interestRate,
                BigDecimal penaltyRate, UUID paymentMethodId, String notes) {
        super(userId);
        this.originalAmount = originalAmount;
        this.contractDate = contractDate;
        this.firstDueDate = firstDueDate;
        this.installmentsCount = installmentsCount;
        this.interestRate = interestRate;
        edit(name, creditor, categoryId, description, penaltyRate, paymentMethodId, notes);
    }

    public void edit(String name, String creditor, UUID categoryId, String description, BigDecimal penaltyRate,
                     UUID paymentMethodId, String notes) {
        this.name = name;
        this.creditor = creditor;
        this.categoryId = categoryId;
        this.description = description;
        this.penaltyRate = penaltyRate;
        this.paymentMethodId = paymentMethodId;
        this.notes = notes;
    }

    public String getName() { return name; }
    public String getCreditor() { return creditor; }
    public UUID getCategoryId() { return categoryId; }
    public String getDescription() { return description; }
    public BigDecimal getOriginalAmount() { return originalAmount; }
    public LocalDate getContractDate() { return contractDate; }
    public LocalDate getFirstDueDate() { return firstDueDate; }
    public int getInstallmentsCount() { return installmentsCount; }
    public BigDecimal getInterestRate() { return interestRate; }
    public BigDecimal getPenaltyRate() { return penaltyRate; }
    public UUID getPaymentMethodId() { return paymentMethodId; }
    public String getNotes() { return notes; }
}
