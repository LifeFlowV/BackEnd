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

    @Column(name = "event_id", nullable = false) private UUID eventId;
    @Column(name = "occurrence_date") private LocalDate occurrenceDate;
    @Column(nullable = false, precision = 15, scale = 2, updatable = false) private BigDecimal amount;
    @Column(name = "entry_date", nullable = false, updatable = false) private LocalDate entryDate;
    @Column(length = 120, updatable = false) private String note;

    protected EventReserveEntry() { }

    public EventReserveEntry(UUID userId, UUID eventId, LocalDate occurrenceDate, BigDecimal amount, LocalDate entryDate, String note) {
        super(userId);
        moveTo(eventId, occurrenceDate);
        this.amount = amount;
        this.entryDate = entryDate;
        this.note = note;
    }

    public void moveTo(UUID eventId, LocalDate occurrenceDate) {
        this.eventId = eventId;
        this.occurrenceDate = occurrenceDate;
    }

    public UUID getEventId() { return eventId; }
    public LocalDate getOccurrenceDate() { return occurrenceDate; }
    public BigDecimal getAmount() { return amount; }
    public LocalDate getEntryDate() { return entryDate; }
    public String getNote() { return note; }
}
