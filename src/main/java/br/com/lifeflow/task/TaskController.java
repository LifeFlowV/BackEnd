package br.com.lifeflow.task;

import br.com.lifeflow.recurrence.dto.RecurrenceDtos.Scope;
import br.com.lifeflow.security.AuthUser;
import br.com.lifeflow.task.dto.TaskDtos.*;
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
@RequestMapping("/api/tasks")
public class TaskController {

    private static final String ISO = "yyyy-MM-dd";
    private final TaskService service;

    public TaskController(TaskService service) {
        this.service = service;
    }

    @GetMapping
    public List<TaskResponse> list(@AuthenticationPrincipal AuthUser user,
            @RequestParam(required = false) @DateTimeFormat(pattern = ISO) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(pattern = ISO) LocalDate to,
            @RequestParam(required = false) TaskStatus status, @RequestParam(required = false) TaskPriority priority,
            @RequestParam(required = false) UUID categoryId, @RequestParam(required = false) UUID tagId, @RequestParam(required = false) String q) {
        return service.list(user.getId(), new TaskService.Filter(from, to, status, priority, categoryId, tagId, q));
    }

    @GetMapping("/history")
    public List<HistoryEntry> history(@AuthenticationPrincipal AuthUser user,
            @RequestParam @DateTimeFormat(pattern = ISO) LocalDate from, @RequestParam @DateTimeFormat(pattern = ISO) LocalDate to) {
        return service.history(user.getId(), from, to);
    }

    @GetMapping("/{id}")
    public TaskResponse get(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id) {
        return service.get(user.getId(), id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public TaskResponse create(@AuthenticationPrincipal AuthUser user, @Valid @RequestBody TaskRequest body) {
        return service.create(user.getId(), body);
    }

    @PutMapping("/{id}")
    public TaskResponse update(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id, @Valid @RequestBody TaskRequest body,
            @RequestParam(required = false) Scope scope, @RequestParam(required = false) @DateTimeFormat(pattern = ISO) LocalDate occurrence) {
        return service.update(user.getId(), id, body, scope, occurrence);
    }

    @PatchMapping("/{id}/schedule")
    public TaskResponse schedule(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id, @RequestBody SchedulePatch body,
            @RequestParam(required = false) Scope scope, @RequestParam(required = false) @DateTimeFormat(pattern = ISO) LocalDate occurrence) {
        return service.reschedule(user.getId(), id, body, scope, occurrence);
    }

    @PostMapping("/{id}/status")
    public TaskResponse status(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id, @RequestBody StatusRequest body,
            @RequestParam(required = false) @DateTimeFormat(pattern = ISO) LocalDate occurrence) {
        return service.changeStatus(user.getId(), id, body.status() == null ? TaskStatus.PENDING : body.status(), occurrence);
    }

    @PostMapping("/{id}/duplicate")
    @ResponseStatus(HttpStatus.CREATED)
    public TaskResponse duplicate(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id) {
        return service.duplicate(user.getId(), id);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id,
            @RequestParam(required = false) Scope scope, @RequestParam(required = false) @DateTimeFormat(pattern = ISO) LocalDate occurrence) {
        service.delete(user.getId(), id, scope, occurrence);
        return ResponseEntity.noContent().build();
    }
}
