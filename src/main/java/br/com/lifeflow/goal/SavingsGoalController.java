package br.com.lifeflow.goal;

import br.com.lifeflow.goal.dto.GoalDtos.*;
import br.com.lifeflow.security.AuthUser;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

/** Metas de economia. Guardar e retirar devolvem a meta atualizada. */
@RestController
@RequestMapping("/api/goals")
public class SavingsGoalController {

    private final SavingsGoalService service;

    public SavingsGoalController(SavingsGoalService service) {
        this.service = service;
    }

    @GetMapping
    public GoalsOverview overview(@AuthenticationPrincipal AuthUser user) {
        return service.overview(user.getId());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public GoalResponse create(@AuthenticationPrincipal AuthUser user, @Valid @RequestBody GoalRequest body) {
        return service.create(user.getId(), body);
    }

    @PutMapping("/{id}")
    public GoalResponse update(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id, @Valid @RequestBody GoalRequest body) {
        return service.update(user.getId(), id, body);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id) {
        service.delete(user.getId(), id);
    }

    @PostMapping("/{id}/entries")
    @ResponseStatus(HttpStatus.CREATED)
    public GoalResponse addEntry(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id, @Valid @RequestBody EntryRequest body) {
        return service.addEntry(user.getId(), id, body);
    }

    @DeleteMapping("/{id}/entries/{entryId}")
    public GoalResponse deleteEntry(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id, @PathVariable UUID entryId) {
        return service.deleteEntry(user.getId(), id, entryId);
    }
}
