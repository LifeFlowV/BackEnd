package br.com.lifeflow.task.dto;

import br.com.lifeflow.recurrence.dto.RecurrenceDtos.RecurrenceRequest;
import br.com.lifeflow.recurrence.dto.RecurrenceDtos.RecurrenceResponse;
import br.com.lifeflow.task.TaskPriority;
import br.com.lifeflow.task.TaskStatus;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public final class TaskDtos {

    private TaskDtos() { }

    public record TaskRequest(
            @NotBlank(message = "Informe o título.") @Size(max = 160, message = "O título deve ter no máximo 160 caracteres.") String title,
            @Size(max = 1000, message = "A descrição deve ter no máximo 1000 caracteres.") String description,
            LocalDate date, LocalTime startTime, LocalTime endTime, TaskPriority priority, TaskStatus status, UUID categoryId,
            @Size(max = 500, message = "As observações devem ter no máximo 500 caracteres.") String notes,
            Set<UUID> tagIds, UUID parentTaskId, @Valid RecurrenceRequest recurrence) { }

    /** Alteração de agenda (arrastar/redimensionar no calendário). */
    public record SchedulePatch(LocalDate date, LocalTime startTime, LocalTime endTime) { }

    public record StatusRequest(TaskStatus status) { }

    public record TaskResponse(UUID id, UUID parentTaskId, String title, String description, LocalDate date, LocalTime startTime,
                               LocalTime endTime, TaskPriority priority, TaskStatus status, UUID categoryId, String notes,
                               Instant completedAt, Set<UUID> tagIds, RecurrenceResponse recurrence, boolean overdue,
                               LocalDate nextOccurrence, List<TaskResponse> subtasks, int subtaskTotal, int subtaskDone) { }

    public record HistoryEntry(UUID taskId, String title, Instant completedAt, LocalDate occurrenceDate) { }
}
