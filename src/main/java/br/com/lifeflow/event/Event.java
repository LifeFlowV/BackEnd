package br.com.lifeflow.event;

import br.com.lifeflow.common.entity.UserOwnedEntity;
import jakarta.persistence.*;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import org.hibernate.annotations.BatchSize;

/** Compromisso com horário (ou dia inteiro). Data e hora locais, sem conversão de fuso (ADR-015). */
@Entity
@Table(name = "event")
public class Event extends UserOwnedEntity {

    @Column(nullable = false, length = 160) private String title;
    @Column(length = 1000) private String description;
    @Column(name = "event_date", nullable = false) private LocalDate eventDate;
    @Column(name = "start_time") private LocalTime startTime;
    @Column(name = "end_time") private LocalTime endTime;
    @Column(name = "all_day", nullable = false) private boolean allDay;
    @Column(length = 160) private String location;
    @Column(name = "category_id") private UUID categoryId;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 12) private EventStatus status = EventStatus.SCHEDULED;
    @Column(length = 500) private String notes;
    @Column(name = "recurrence_rule_id") private UUID recurrenceRuleId;

    @ElementCollection
    @CollectionTable(name = "event_tag", joinColumns = @JoinColumn(name = "event_id"))
    @Column(name = "tag_id")
    @BatchSize(size = 50)
    private Set<UUID> tagIds = new HashSet<>();

    protected Event() { }

    public Event(UUID userId) { super(userId); }

    public void fill(String title, String description, LocalDate date, LocalTime start, LocalTime end, boolean allDay, String location,
                     UUID categoryId, String notes) {
        this.title = title;
        this.description = description;
        this.eventDate = date;
        this.allDay = allDay;
        this.startTime = allDay ? null : start;
        this.endTime = allDay ? null : end;
        this.location = location;
        this.categoryId = categoryId;
        this.notes = notes;
    }

    public void setTags(Set<UUID> ids) {
        tagIds.clear();
        tagIds.addAll(ids);
    }

    public String getTitle() { return title; }
    public String getDescription() { return description; }
    public LocalDate getEventDate() { return eventDate; }
    public void setEventDate(LocalDate d) { this.eventDate = d; }
    public LocalTime getStartTime() { return startTime; }
    public LocalTime getEndTime() { return endTime; }
    public boolean isAllDay() { return allDay; }
    public String getLocation() { return location; }
    public UUID getCategoryId() { return categoryId; }
    public EventStatus getStatus() { return status; }
    public void setStatus(EventStatus status) { this.status = status; }
    public String getNotes() { return notes; }
    public UUID getRecurrenceRuleId() { return recurrenceRuleId; }
    public void setRecurrenceRuleId(UUID id) { this.recurrenceRuleId = id; }
    public Set<UUID> getTagIds() { return tagIds; }
}
