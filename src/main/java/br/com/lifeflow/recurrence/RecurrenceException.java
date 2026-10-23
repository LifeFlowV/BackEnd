package br.com.lifeflow.recurrence;

import br.com.lifeflow.common.entity.UserOwnedEntity;
import jakarta.persistence.*;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "recurrence_exception")
public class RecurrenceException extends UserOwnedEntity {

    @Column(name = "rule_id", nullable = false, updatable = false) private UUID ruleId;
    @Column(name = "occurrence_date", nullable = false, updatable = false) private LocalDate occurrenceDate;

    protected RecurrenceException() { }

    public RecurrenceException(UUID userId, UUID ruleId, LocalDate occurrenceDate) {
        super(userId);
        this.ruleId = ruleId;
        this.occurrenceDate = occurrenceDate;
    }

    public UUID getRuleId() { return ruleId; }
    public LocalDate getOccurrenceDate() { return occurrenceDate; }
}
