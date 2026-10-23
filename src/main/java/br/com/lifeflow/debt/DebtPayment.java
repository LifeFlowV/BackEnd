package br.com.lifeflow.debt;

import br.com.lifeflow.common.entity.UserOwnedEntity;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "debt_payment")
public class DebtPayment extends UserOwnedEntity {

    @Column(name = "installment_id", nullable = false, updatable = false) private UUID installmentId;
    @Column(nullable = false, precision = 15, scale = 2, updatable = false) private BigDecimal amount;
    @Column(name = "paid_date", nullable = false, updatable = false) private LocalDate paidDate;
    @Column(name = "account_id", nullable = false, updatable = false) private UUID accountId;
    @Column(name = "transaction_id") private UUID transactionId;
    @Column(length = 255) private String notes;

    protected DebtPayment() { }

    public DebtPayment(UUID userId, UUID installmentId, BigDecimal amount, LocalDate paidDate, UUID accountId, String notes) {
        super(userId);
        this.installmentId = installmentId;
        this.amount = amount;
        this.paidDate = paidDate;
        this.accountId = accountId;
        this.notes = notes;
    }

    public UUID getInstallmentId() { return installmentId; }
    public BigDecimal getAmount() { return amount; }
    public LocalDate getPaidDate() { return paidDate; }
    public UUID getAccountId() { return accountId; }
    public UUID getTransactionId() { return transactionId; }
    public void setTransactionId(UUID transactionId) { this.transactionId = transactionId; }
    public String getNotes() { return notes; }
}
