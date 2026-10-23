package br.com.lifeflow.card;

import br.com.lifeflow.common.entity.UserOwnedEntity;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** A compra original (uma obrigação total). As parcelas são registros próprios; nunca "N compras". */
@Entity
@Table(name = "card_purchase")
public class CardPurchase extends UserOwnedEntity {

    @Column(name = "card_id", nullable = false, updatable = false) private UUID cardId;
    @Column(nullable = false, length = 120) private String description;
    @Column(name = "total_amount", nullable = false, precision = 15, scale = 2, updatable = false) private BigDecimal totalAmount;
    @Column(name = "installments_count", nullable = false, updatable = false) private int installmentsCount;
    @Column(name = "purchase_date", nullable = false, updatable = false) private LocalDate purchaseDate;
    @Column(name = "category_id") private UUID categoryId;
    @Column(length = 500) private String notes;

    protected CardPurchase() { }

    public CardPurchase(UUID userId, UUID cardId, String description, BigDecimal totalAmount, int installmentsCount,
                        LocalDate purchaseDate, UUID categoryId, String notes) {
        super(userId);
        this.cardId = cardId;
        this.totalAmount = totalAmount;
        this.installmentsCount = installmentsCount;
        this.purchaseDate = purchaseDate;
        edit(description, categoryId, notes);
    }

    public void edit(String description, UUID categoryId, String notes) {
        this.description = description;
        this.categoryId = categoryId;
        this.notes = notes;
    }

    public UUID getCardId() { return cardId; }
    public String getDescription() { return description; }
    public BigDecimal getTotalAmount() { return totalAmount; }
    public int getInstallmentsCount() { return installmentsCount; }
    public LocalDate getPurchaseDate() { return purchaseDate; }
    public UUID getCategoryId() { return categoryId; }
    public String getNotes() { return notes; }
}
