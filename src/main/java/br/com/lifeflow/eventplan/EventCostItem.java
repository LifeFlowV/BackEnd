package br.com.lifeflow.eventplan;

import br.com.lifeflow.common.entity.UserOwnedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** Custo estimado de um evento. Itens com o mesmo {@code optionGroup} são alternativas: só o escolhido conta. */
@Entity
@Table(name = "event_cost_item")
public class EventCostItem extends UserOwnedEntity {

    @Column(name = "event_id", nullable = false) private UUID eventId;
    /** Data da repetição em eventos que se repetem; nulo nos demais. */
    @Column(name = "occurrence_date") private LocalDate occurrenceDate;
    @Column(nullable = false, length = 120) private String description;
    @Column(name = "category_id") private UUID categoryId;
    @Column(nullable = false, precision = 15, scale = 2) private BigDecimal amount;
    @Column(name = "option_group", length = 60) private String optionGroup;
    @Column(nullable = false) private boolean selected = true;
    /** Despesa registrada a partir deste item (planejado × realizado). */
    @Column(name = "transaction_id") private UUID transactionId;
    /** Compra no cartão que cobriu este item (alternativa à despesa). */
    @Column(name = "card_purchase_id") private UUID cardPurchaseId;

    protected EventCostItem() { }

    public EventCostItem(UUID userId, UUID eventId, LocalDate occurrenceDate) {
        super(userId);
        moveTo(eventId, occurrenceDate);
    }

    /** Acompanha mudanças na série (dividir, mudar o dia, passar a repetir). */
    public void moveTo(UUID eventId, LocalDate occurrenceDate) {
        this.eventId = eventId;
        this.occurrenceDate = occurrenceDate;
    }

    public void fill(String description, UUID categoryId, BigDecimal amount, String optionGroup) {
        this.description = description;
        this.categoryId = categoryId;
        this.amount = amount;
        this.optionGroup = optionGroup;
    }

    public UUID getEventId() { return eventId; }
    public LocalDate getOccurrenceDate() { return occurrenceDate; }
    public String getDescription() { return description; }
    public UUID getCategoryId() { return categoryId; }
    public BigDecimal getAmount() { return amount; }
    public String getOptionGroup() { return optionGroup; }
    public boolean isSelected() { return selected; }
    public void setSelected(boolean selected) { this.selected = selected; }
    public UUID getTransactionId() { return transactionId; }
    public void setTransactionId(UUID transactionId) { this.transactionId = transactionId; }
    public UUID getCardPurchaseId() { return cardPurchaseId; }
    public void setCardPurchaseId(UUID cardPurchaseId) { this.cardPurchaseId = cardPurchaseId; }
}
