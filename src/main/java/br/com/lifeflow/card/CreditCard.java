package br.com.lifeflow.card;

import br.com.lifeflow.common.entity.UserOwnedEntity;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.util.UUID;

@Entity
@Table(name = "credit_card")
public class CreditCard extends UserOwnedEntity {

    @Column(nullable = false, length = 80) private String name;
    @Column(length = 80) private String institution;
    @Column(length = 30) private String brand;
    @Column(name = "credit_limit", nullable = false, precision = 15, scale = 2) private BigDecimal creditLimit;
    @Column(name = "closing_day", nullable = false) private int closingDay;
    @Column(name = "due_day", nullable = false) private int dueDay;
    @Column(name = "payment_account_id", nullable = false) private UUID paymentAccountId;
    @Column(nullable = false) private boolean active = true;
    @Column(length = 500) private String notes;

    protected CreditCard() { }

    public CreditCard(UUID userId, String name, String institution, String brand, BigDecimal creditLimit, int closingDay,
                      int dueDay, UUID paymentAccountId, String notes) {
        super(userId);
        update(name, institution, brand, creditLimit, closingDay, dueDay, paymentAccountId, notes);
    }

    public void update(String name, String institution, String brand, BigDecimal creditLimit, int closingDay, int dueDay,
                       UUID paymentAccountId, String notes) {
        this.name = name;
        this.institution = institution;
        this.brand = brand;
        this.creditLimit = creditLimit;
        this.closingDay = closingDay;
        this.dueDay = dueDay;
        this.paymentAccountId = paymentAccountId;
        this.notes = notes;
    }

    public String getName() { return name; }
    public String getInstitution() { return institution; }
    public String getBrand() { return brand; }
    public BigDecimal getCreditLimit() { return creditLimit; }
    public int getClosingDay() { return closingDay; }
    public int getDueDay() { return dueDay; }
    public UUID getPaymentAccountId() { return paymentAccountId; }
    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }
    public String getNotes() { return notes; }
}
