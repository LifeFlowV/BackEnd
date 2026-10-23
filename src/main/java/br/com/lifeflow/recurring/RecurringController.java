package br.com.lifeflow.recurring;

import br.com.lifeflow.recurring.dto.RecurringDtos.*;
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
@RequestMapping("/api/recurring")
public class RecurringController {

    private final RecurringService service;

    public RecurringController(RecurringService service) {
        this.service = service;
    }

    @GetMapping
    public List<RecurringResponse> list(@AuthenticationPrincipal AuthUser user) {
        return service.list(user.getId());
    }

    @GetMapping("/occurrences")
    public List<Occurrence> occurrences(@AuthenticationPrincipal AuthUser user,
            @RequestParam @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate from, @RequestParam @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate to) {
        return service.occurrences(user.getId(), from, to);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public RecurringResponse create(@AuthenticationPrincipal AuthUser user, @Valid @RequestBody RecurringRequest body) {
        return service.create(user.getId(), body);
    }

    @PutMapping("/{id}")
    public RecurringResponse update(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id, @Valid @RequestBody RecurringRequest body) {
        return service.update(user.getId(), id, body);
    }

    @PostMapping("/{id}/activate")
    public RecurringResponse activate(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id) {
        return service.setActive(user.getId(), id, true);
    }

    @PostMapping("/{id}/deactivate")
    public RecurringResponse deactivate(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id) {
        return service.setActive(user.getId(), id, false);
    }

    @PostMapping("/{id}/settle")
    public Occurrence settle(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id, @Valid @RequestBody SettleRecurringRequest body) {
        return service.settle(user.getId(), id, body);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id) {
        service.delete(user.getId(), id);
        return ResponseEntity.noContent().build();
    }
}
