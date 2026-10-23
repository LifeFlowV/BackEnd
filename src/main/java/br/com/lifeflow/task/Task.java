package br.com.lifeflow.task;

import br.com.lifeflow.common.entity.UserOwnedEntity;
import jakarta.persistence.*;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import org.hibernate.annotations.BatchSize;

@Entity
@Table(name = "task")
public class Task extends UserOwnedEntity {

    @Column(name = "parent_task_id", updatable = false) private UUID parentTaskId;
    @Column(nullable = false, length = 160) private String title;
    @Column(length = 1000) private String description;
    @Column(name = "task_date") private LocalDate taskDate;
    @Column(name = "start_time") private LocalTime startTime;
    @Column(name = "end_time") private LocalTime endTime;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 10) private TaskPriority priority = TaskPriority.NORMAL;
    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 12) private TaskStatus status = TaskStatus.PENDING;
    @Column(name = "category_id") private UUID categoryId;
    @Column(length = 500) private String notes;
    @Column(name = "completed_at") private Instant completedAt;
    @Column(name = "recurrence_rule_id") private UUID recurrenceRuleId;

    @ElementCollection
    @CollectionTable(name = "task_tag", joinColumns = @JoinColumn(name = "task_id"))
    @Column(name = "tag_id")
    @BatchSize(size = 50)
    private Set<UUID> tagIds = new HashSet<>();

    protected Task() { }

    public Task(UUID userId, UUID parentTaskId) {
        super(userId);
        this.parentTaskId = parentTaskId;
    }

    public void fill(String title, String description, LocalDate date, LocalTime start, LocalTime end, TaskPriority priority,
                     UUID categoryId, String notes) {
        this.title = title;
        this.description = description;
        this.taskDate = date;
        this.startTime = start;
        this.endTime = end;
        this.priority = priority == null ? TaskPriority.NORMAL : priority;
        this.categoryId = categoryId;
        this.notes = notes;
    }

    public void changeStatus(TaskStatus status, Instant now) {
        this.status = status;
        this.completedAt = status == TaskStatus.DONE ? now : null;
    }

    public void setTags(Set<UUID> ids) {
        tagIds.clear();
        tagIds.addAll(ids);
    }

    public UUID getParentTaskId() { return parentTaskId; }
    public String getTitle() { return title; }
    public String getDescription() { return description; }
    public LocalDate getTaskDate() { return taskDate; }
    public LocalTime getStartTime() { return startTime; }
    public LocalTime getEndTime() { return endTime; }
    public TaskPriority getPriority() { return priority; }
    public TaskStatus getStatus() { return status; }
    public UUID getCategoryId() { return categoryId; }
    public String getNotes() { return notes; }
    public Instant getCompletedAt() { return completedAt; }
    public UUID getRecurrenceRuleId() { return recurrenceRuleId; }
    public void setRecurrenceRuleId(UUID id) { this.recurrenceRuleId = id; }
    public void setTaskDate(LocalDate d) { this.taskDate = d; }
    public Set<UUID> getTagIds() { return tagIds; }
}
