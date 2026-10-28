package br.com.lifeflow.budget;

import br.com.lifeflow.common.entity.UserOwnedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.util.UUID;

@Entity
@Table(name = "monthly_budget")
public class MonthlyBudget extends UserOwnedEntity {

    @Column(name = "category_id", nullable = false, updatable = false)
    private UUID categoryId;

    @Column(nullable = false, length = 7, updatable = false)
    private String month;

    @Column(name = "limit_amount", nullable = false, precision = 15, scale = 2)
    private BigDecimal limitAmount;

    protected MonthlyBudget() { }

    public MonthlyBudget(UUID userId, UUID categoryId, String month, BigDecimal limitAmount) {
        super(userId);
        this.categoryId = categoryId;
        this.month = month;
        this.limitAmount = limitAmount;
    }

    public void setLimitAmount(BigDecimal limitAmount) { this.limitAmount = limitAmount; }
    public UUID getCategoryId() { return categoryId; }
    public String getMonth() { return month; }
    public BigDecimal getLimitAmount() { return limitAmount; }
}
