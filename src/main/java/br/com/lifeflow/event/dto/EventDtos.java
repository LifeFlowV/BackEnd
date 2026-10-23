package br.com.lifeflow.event.dto;

import br.com.lifeflow.event.EventStatus;
import br.com.lifeflow.recurrence.dto.RecurrenceDtos.RecurrenceRequest;
import br.com.lifeflow.recurrence.dto.RecurrenceDtos.RecurrenceResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Set;
import java.util.UUID;

public final class EventDtos {

    private EventDtos() { }

    public record EventRequest(
            @NotBlank(message = "Informe o título.") @Size(max = 160, message = "O título deve ter no máximo 160 caracteres.") String title,
            @Size(max = 1000, message = "A descrição deve ter no máximo 1000 caracteres.") String description,
            @NotNull(message = "Informe a data.") LocalDate date, LocalTime startTime, LocalTime endTime, boolean allDay,
            @Size(max = 160, message = "O local deve ter no máximo 160 caracteres.") String location, UUID categoryId,
            @Size(max = 500, message = "As observações devem ter no máximo 500 caracteres.") String notes,
            Set<UUID> tagIds, @Valid RecurrenceRequest recurrence) { }

    public record EventSchedulePatch(LocalDate date, LocalTime startTime, LocalTime endTime, Boolean allDay) { }

    public record EventStatusRequest(EventStatus status) { }

    /** {@code hasConflict}: há outro item com horário sobreposto no mesmo dia (aviso, não bloqueio). */
    public record EventResponse(UUID id, String title, String description, LocalDate date, LocalTime startTime, LocalTime endTime,
                                boolean allDay, String location, UUID categoryId, EventStatus status, String notes, Set<UUID> tagIds,
                                RecurrenceResponse recurrence, boolean hasConflict) { }
}
