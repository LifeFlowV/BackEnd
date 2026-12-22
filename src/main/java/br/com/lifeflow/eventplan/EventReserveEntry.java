package br.com.lifeflow.eventplan;

import br.com.lifeflow.common.entity.UserOwnedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** Dinheiro separado (positivo) ou liberado (negativo) para um evento. Não movimenta contas. */
@Entity
@Table(name = "event_reserve_entry")
public class EventReserveEntry extends UserOwnedEntity {

    @Column(name = "event_id", nullable = false, updatable = false) private UUID eventId;
    @Column(nullable = false, precision = 15, scale = 2, updatable = false) private BigDecimal amount;
    @Column(name = "entry_date", nullable = false, updatable = false) private LocalDate entryDate;
    @Column(length = 120, updatable = false) private String note;

    protected EventReserveEntry() { }

    public EventReserveEntry(UUID userId, UUID eventId, BigDecimal amount, LocalDate entryDate, String note) {
        super(userId);
        this.eventId = eventId;
        this.amount = amount;
        this.entryDate = entryDate;
        this.note = note;
    }

    public UUID getEventId() { return eventId; }
    public BigDecimal getAmount() { return amount; }
    public LocalDate getEntryDate() { return entryDate; }
    public String getNote() { return note; }
}
