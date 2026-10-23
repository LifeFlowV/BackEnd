package br.com.lifeflow.card;

import br.com.lifeflow.common.entity.UserOwnedEntity;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "invoice_payment")
public class InvoicePayment extends UserOwnedEntity {

    @Column(name = "invoice_id", nullable = false, updatable = false) private UUID invoiceId;
    @Column(name = "account_id", nullable = false, updatable = false) private UUID accountId;
    @Column(nullable = false, precision = 15, scale = 2, updatable = false) private BigDecimal amount;
    @Column(name = "paid_date", nullable = false, updatable = false) private LocalDate paidDate;
    @Column(name = "transaction_id") private UUID transactionId;

    protected InvoicePayment() { }

    public InvoicePayment(UUID userId, UUID invoiceId, UUID accountId, BigDecimal amount, LocalDate paidDate) {
        super(userId);
        this.invoiceId = invoiceId;
        this.accountId = accountId;
        this.amount = amount;
        this.paidDate = paidDate;
    }

    public UUID getInvoiceId() { return invoiceId; }
    public UUID getAccountId() { return accountId; }
    public BigDecimal getAmount() { return amount; }
    public LocalDate getPaidDate() { return paidDate; }
    public UUID getTransactionId() { return transactionId; }
    public void setTransactionId(UUID transactionId) { this.transactionId = transactionId; }
}
