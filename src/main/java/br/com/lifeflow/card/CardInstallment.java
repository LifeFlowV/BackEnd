package br.com.lifeflow.card;

import br.com.lifeflow.common.entity.UserOwnedEntity;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "card_installment")
public class CardInstallment extends UserOwnedEntity {

    @Column(name = "purchase_id", nullable = false, updatable = false) private UUID purchaseId;
    @Column(name = "invoice_id", nullable = false, updatable = false) private UUID invoiceId;
    @Column(nullable = false, updatable = false) private int number;
    @Column(nullable = false, precision = 15, scale = 2, updatable = false) private BigDecimal amount;
    @Column(name = "paid_date") private LocalDate paidDate;

    protected CardInstallment() { }

    public CardInstallment(UUID userId, UUID purchaseId, UUID invoiceId, int number, BigDecimal amount) {
        super(userId);
        this.purchaseId = purchaseId;
        this.invoiceId = invoiceId;
        this.number = number;
        this.amount = amount;
    }

    public UUID getPurchaseId() { return purchaseId; }
    public UUID getInvoiceId() { return invoiceId; }
    public int getNumber() { return number; }
    public BigDecimal getAmount() { return amount; }
    public LocalDate getPaidDate() { return paidDate; }
    public void setPaidDate(LocalDate paidDate) { this.paidDate = paidDate; }
}
