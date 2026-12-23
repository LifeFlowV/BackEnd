package br.com.lifeflow.goal;

import br.com.lifeflow.common.entity.UserOwnedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** Quanto a pessoa quer juntar e, opcionalmente, até quando. */
@Entity
@Table(name = "savings_goal")
public class SavingsGoal extends UserOwnedEntity {

    @Column(nullable = false, length = 80) private String name;
    @Column(name = "target_amount", nullable = false, precision = 15, scale = 2) private BigDecimal targetAmount;
    @Column(name = "target_date") private LocalDate targetDate;

    protected SavingsGoal() { }

    public SavingsGoal(UUID userId) {
        super(userId);
    }

    public void fill(String name, BigDecimal targetAmount, LocalDate targetDate) {
        this.name = name;
        this.targetAmount = targetAmount;
        this.targetDate = targetDate;
    }

    public String getName() { return name; }
    public BigDecimal getTargetAmount() { return targetAmount; }
    public LocalDate getTargetDate() { return targetDate; }
}
