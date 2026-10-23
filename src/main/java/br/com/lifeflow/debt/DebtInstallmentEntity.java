package br.com.lifeflow.debt;

import br.com.lifeflow.common.entity.UserOwnedEntity;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** Parcela da dívida. O valor pago é sempre a soma dos pagamentos (nunca armazenado). */
@Entity
@Table(name = "debt_installment")
public class DebtInstallmentEntity extends UserOwnedEntity {

    @Column(name = "debt_id", nullable = false, updatable = false) private UUID debtId;
    @Column(nullable = false, updatable = false) private int number;
    @Column(nullable = false, precision = 15, scale = 2, updatable = false) private BigDecimal principal;
    @Column(nullable = false, precision = 15, scale = 2, updatable = false) private BigDecimal interest;
    @Column(nullable = false, precision = 15, scale = 2) private BigDecimal adjustment = BigDecimal.ZERO.setScale(2);
    @Column(name = "due_date", nullable = false) private LocalDate dueDate;

    protected DebtInstallmentEntity() { }

    public DebtInstallmentEntity(UUID userId, UUID debtId, int number, BigDecimal principal, BigDecimal interest, LocalDate dueDate) {
        super(userId);
        this.debtId = debtId;
        this.number = number;
        this.principal = principal;
        this.interest = interest;
        this.dueDate = dueDate;
    }

    public BigDecimal totalDue() { return principal.add(interest).add(adjustment); }

    public UUID getDebtId() { return debtId; }
    public int getNumber() { return number; }
    public BigDecimal getPrincipal() { return principal; }
    public BigDecimal getInterest() { return interest; }
    public BigDecimal getAdjustment() { return adjustment; }
    public void setAdjustment(BigDecimal adjustment) { this.adjustment = adjustment; }
    public LocalDate getDueDate() { return dueDate; }
}
