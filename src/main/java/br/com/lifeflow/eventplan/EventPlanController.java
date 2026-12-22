package br.com.lifeflow.eventplan;

import br.com.lifeflow.eventplan.dto.EventPlanDtos.*;
import br.com.lifeflow.security.AuthUser;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

/** Custo estimado e reserva de eventos. Toda alteração devolve o planejamento atualizado. */
@RestController
@RequestMapping("/api")
public class EventPlanController {

    private final EventPlanService service;

    public EventPlanController(EventPlanService service) {
        this.service = service;
    }

    @GetMapping("/event-plans")
    public PlansOverview overview(@AuthenticationPrincipal AuthUser user) {
        return service.overview(user.getId());
    }

    @GetMapping("/events/{eventId}/plan")
    public PlanResponse get(@AuthenticationPrincipal AuthUser user, @PathVariable UUID eventId) {
        return service.get(user.getId(), eventId);
    }

    @PostMapping("/events/{eventId}/plan/items")
    @ResponseStatus(HttpStatus.CREATED)
    public PlanResponse addItem(@AuthenticationPrincipal AuthUser user, @PathVariable UUID eventId, @Valid @RequestBody CostItemRequest body) {
        return service.addItem(user.getId(), eventId, body);
    }

    @PutMapping("/events/{eventId}/plan/items/{itemId}")
    public PlanResponse updateItem(@AuthenticationPrincipal AuthUser user, @PathVariable UUID eventId, @PathVariable UUID itemId,
                                   @Valid @RequestBody CostItemRequest body) {
        return service.updateItem(user.getId(), eventId, itemId, body);
    }

    @DeleteMapping("/events/{eventId}/plan/items/{itemId}")
    public PlanResponse deleteItem(@AuthenticationPrincipal AuthUser user, @PathVariable UUID eventId, @PathVariable UUID itemId) {
        return service.deleteItem(user.getId(), eventId, itemId);
    }

    @PostMapping("/events/{eventId}/plan/items/{itemId}/select")
    public PlanResponse select(@AuthenticationPrincipal AuthUser user, @PathVariable UUID eventId, @PathVariable UUID itemId) {
        return service.select(user.getId(), eventId, itemId);
    }

    @PostMapping("/events/{eventId}/plan/items/{itemId}/expense")
    @ResponseStatus(HttpStatus.CREATED)
    public PlanResponse registerExpense(@AuthenticationPrincipal AuthUser user, @PathVariable UUID eventId, @PathVariable UUID itemId,
                                        @Valid @RequestBody ExpenseRequest body) {
        return service.registerExpense(user.getId(), eventId, itemId, body);
    }

    @PostMapping("/events/{eventId}/plan/reserves")
    @ResponseStatus(HttpStatus.CREATED)
    public PlanResponse addReserve(@AuthenticationPrincipal AuthUser user, @PathVariable UUID eventId, @Valid @RequestBody ReserveRequest body) {
        return service.addReserve(user.getId(), eventId, body);
    }

    @DeleteMapping("/events/{eventId}/plan/reserves/{reserveId}")
    public PlanResponse deleteReserve(@AuthenticationPrincipal AuthUser user, @PathVariable UUID eventId, @PathVariable UUID reserveId) {
        return service.deleteReserve(user.getId(), eventId, reserveId);
    }
}
