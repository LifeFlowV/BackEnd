package br.com.lifeflow.goal;

import br.com.lifeflow.common.entity.UserOwnedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** Dinheiro separado (positivo) ou retirado (negativo) de uma meta. Não movimenta contas. */
@Entity
@Table(name = "savings_goal_entry")
public class SavingsGoalEntry extends UserOwnedEntity {

    @Column(name = "goal_id", nullable = false, updatable = false) private UUID goalId;
    @Column(nullable = false, precision = 15, scale = 2, updatable = false) private BigDecimal amount;
    @Column(name = "entry_date", nullable = false, updatable = false) private LocalDate entryDate;
    @Column(length = 120, updatable = false) private String note;

    protected SavingsGoalEntry() { }

    public SavingsGoalEntry(UUID userId, UUID goalId, BigDecimal amount, LocalDate entryDate, String note) {
        super(userId);
        this.goalId = goalId;
        this.amount = amount;
        this.entryDate = entryDate;
        this.note = note;
    }

    public UUID getGoalId() { return goalId; }
    public BigDecimal getAmount() { return amount; }
    public LocalDate getEntryDate() { return entryDate; }
    public String getNote() { return note; }
}
