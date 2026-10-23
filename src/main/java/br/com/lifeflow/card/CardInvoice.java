package br.com.lifeflow.card;

import br.com.lifeflow.common.entity.UserOwnedEntity;
import jakarta.persistence.*;
import java.time.LocalDate;
import java.util.UUID;

/** Fatura de um ciclo do cartão. Total e pagamentos são derivados das parcelas e dos pagamentos (nada redundante). */
@Entity
@Table(name = "card_invoice")
public class CardInvoice extends UserOwnedEntity {

    @Column(name = "card_id", nullable = false, updatable = false) private UUID cardId;
    @Column(name = "closing_date", nullable = false, updatable = false) private LocalDate closingDate;
    @Column(name = "due_date", nullable = false) private LocalDate dueDate;
    @Column(name = "paid_date") private LocalDate paidDate;

    protected CardInvoice() { }

    public CardInvoice(UUID userId, UUID cardId, LocalDate closingDate, LocalDate dueDate) {
        super(userId);
        this.cardId = cardId;
        this.closingDate = closingDate;
        this.dueDate = dueDate;
    }

    public UUID getCardId() { return cardId; }
    public LocalDate getClosingDate() { return closingDate; }
    public LocalDate getDueDate() { return dueDate; }
    public LocalDate getPaidDate() { return paidDate; }
    public void setPaidDate(LocalDate paidDate) { this.paidDate = paidDate; }
}
