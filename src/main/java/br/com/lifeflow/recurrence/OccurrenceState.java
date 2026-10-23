package br.com.lifeflow.recurrence;

import br.com.lifeflow.common.entity.UserOwnedEntity;
import jakarta.persistence.*;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** Estado de uma ocorrência específica de uma tarefa/evento recorrente. */
@Entity
@Table(name = "occurrence_state")
public class OccurrenceState extends UserOwnedEntity {

    @Column(name = "item_type", nullable = false, updatable = false, length = 10) private String itemType;
    @Column(name = "item_id", nullable = false, updatable = false) private UUID itemId;
    @Column(name = "occurrence_date", nullable = false, updatable = false) private LocalDate occurrenceDate;
    @Column(nullable = false, length = 12) private String status;
    @Column(name = "completed_at") private Instant completedAt;

    protected OccurrenceState() { }

    public OccurrenceState(UUID userId, String itemType, UUID itemId, LocalDate occurrenceDate, String status, Instant completedAt) {
        super(userId);
        this.itemType = itemType;
        this.itemId = itemId;
        this.occurrenceDate = occurrenceDate;
        this.status = status;
        this.completedAt = completedAt;
    }

    public void change(String status, Instant completedAt) {
        this.status = status;
        this.completedAt = completedAt;
    }

    public String getItemType() { return itemType; }
    public UUID getItemId() { return itemId; }
    public LocalDate getOccurrenceDate() { return occurrenceDate; }
    public String getStatus() { return status; }
    public Instant getCompletedAt() { return completedAt; }
}
