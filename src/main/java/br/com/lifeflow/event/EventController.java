package br.com.lifeflow.event;

import br.com.lifeflow.event.dto.EventDtos.*;
import br.com.lifeflow.recurrence.dto.RecurrenceDtos.Scope;
import br.com.lifeflow.security.AuthUser;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/events")
public class EventController {

    private static final String ISO = "yyyy-MM-dd";
    private final EventService service;

    public EventController(EventService service) {
        this.service = service;
    }

    @GetMapping
    public List<EventResponse> list(@AuthenticationPrincipal AuthUser user, @RequestParam(required = false) @DateTimeFormat(pattern = ISO) LocalDate from,
                                    @RequestParam(required = false) @DateTimeFormat(pattern = ISO) LocalDate to) {
        return service.list(user.getId(), from, to);
    }

    @GetMapping("/{id}")
    public EventResponse get(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id) {
        return service.get(user.getId(), id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public EventResponse create(@AuthenticationPrincipal AuthUser user, @Valid @RequestBody EventRequest body) {
        return service.create(user.getId(), body);
    }

    @PutMapping("/{id}")
    public EventResponse update(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id, @Valid @RequestBody EventRequest body,
            @RequestParam(required = false) Scope scope, @RequestParam(required = false) @DateTimeFormat(pattern = ISO) LocalDate occurrence) {
        return service.update(user.getId(), id, body, scope, occurrence);
    }

    @PatchMapping("/{id}/schedule")
    public EventResponse schedule(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id, @RequestBody EventSchedulePatch body,
            @RequestParam(required = false) Scope scope, @RequestParam(required = false) @DateTimeFormat(pattern = ISO) LocalDate occurrence) {
        return service.reschedule(user.getId(), id, body, scope, occurrence);
    }

    @PostMapping("/{id}/status")
    public EventResponse status(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id, @RequestBody EventStatusRequest body,
            @RequestParam(required = false) @DateTimeFormat(pattern = ISO) LocalDate occurrence) {
        return service.changeStatus(user.getId(), id, body.status() == null ? EventStatus.SCHEDULED : body.status(), occurrence);
    }

    @PostMapping("/{id}/duplicate")
    @ResponseStatus(HttpStatus.CREATED)
    public EventResponse duplicate(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id) {
        return service.duplicate(user.getId(), id);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id,
            @RequestParam(required = false) Scope scope, @RequestParam(required = false) @DateTimeFormat(pattern = ISO) LocalDate occurrence) {
        service.delete(user.getId(), id, scope, occurrence);
        return ResponseEntity.noContent().build();
    }
}
