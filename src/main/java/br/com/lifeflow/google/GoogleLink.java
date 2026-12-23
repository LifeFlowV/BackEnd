package br.com.lifeflow.google;

import br.com.lifeflow.common.entity.UserOwnedEntity;
import jakarta.persistence.*;
import java.time.LocalDate;
import java.util.UUID;

/** Liga um compromisso (ou uma data de uma série) a um evento do Google. */
@Entity
@Table(name = "google_link")
public class GoogleLink extends UserOwnedEntity {

    public enum Origin { APP, GOOGLE }

    @Column(name = "event_id", nullable = false) private UUID eventId;
    @Column(name = "occurrence_date") private LocalDate occurrenceDate;
    @Column(name = "google_event_id", nullable = false, length = 1024) private String googleEventId;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 8) private Origin origin;
    @Column(nullable = false) private boolean ignored;
    @Column(name = "event_date", nullable = false) private LocalDate eventDate;
    @Column(nullable = false, columnDefinition = "text") private String snapshot;

    protected GoogleLink() { }

    public GoogleLink(UUID userId, UUID eventId, LocalDate occurrenceDate, String googleEventId, Origin origin,
                      LocalDate eventDate, String snapshot) {
        super(userId);
        this.eventId = eventId;
        this.occurrenceDate = occurrenceDate;
        this.googleEventId = googleEventId;
        this.origin = origin;
        this.eventDate = eventDate;
        this.snapshot = snapshot;
    }

    public void pointTo(UUID eventId, LocalDate occurrenceDate) {
        this.eventId = eventId;
        this.occurrenceDate = occurrenceDate;
    }

    public void synced(LocalDate date, String snapshot) {
        this.eventDate = date;
        this.snapshot = snapshot;
    }

    public void ignore() { this.ignored = true; }

    public UUID getEventId() { return eventId; }
    public LocalDate getOccurrenceDate() { return occurrenceDate; }
    public String getGoogleEventId() { return googleEventId; }
    public Origin getOrigin() { return origin; }
    public boolean isIgnored() { return ignored; }
    public LocalDate getEventDate() { return eventDate; }
    public String getSnapshot() { return snapshot; }
}
