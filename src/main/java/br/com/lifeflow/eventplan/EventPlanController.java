package br.com.lifeflow.eventplan;

import br.com.lifeflow.eventplan.dto.EventPlanDtos.*;
import br.com.lifeflow.security.AuthUser;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

/**
 * Custo estimado e reserva de eventos. Toda alteração devolve o planejamento atualizado. Em eventos que se repetem, o
 * parâmetro {@code occurrence} diz qual data está sendo planejada.
 */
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
    public PlanResponse get(@AuthenticationPrincipal AuthUser user, @PathVariable UUID eventId,
            @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate occurrence) {
        return service.get(user.getId(), eventId, occurrence);
    }

    @PostMapping("/events/{eventId}/plan/items")
    @ResponseStatus(HttpStatus.CREATED)
    public PlanResponse addItem(@AuthenticationPrincipal AuthUser user, @PathVariable UUID eventId, @Valid @RequestBody CostItemRequest body,
            @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate occurrence) {
        return service.addItem(user.getId(), eventId, occurrence, body);
    }

    @PutMapping("/events/{eventId}/plan/items/{itemId}")
    public PlanResponse updateItem(@AuthenticationPrincipal AuthUser user, @PathVariable UUID eventId, @PathVariable UUID itemId, @Valid @RequestBody CostItemRequest body,
            @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate occurrence) {
        return service.updateItem(user.getId(), eventId, occurrence, itemId, body);
    }

    @DeleteMapping("/events/{eventId}/plan/items/{itemId}")
    public PlanResponse deleteItem(@AuthenticationPrincipal AuthUser user, @PathVariable UUID eventId, @PathVariable UUID itemId,
            @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate occurrence) {
        return service.deleteItem(user.getId(), eventId, occurrence, itemId);
    }

    @PostMapping("/events/{eventId}/plan/items/{itemId}/select")
    public PlanResponse select(@AuthenticationPrincipal AuthUser user, @PathVariable UUID eventId, @PathVariable UUID itemId,
            @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate occurrence) {
        return service.select(user.getId(), eventId, occurrence, itemId);
    }

    @PostMapping("/events/{eventId}/plan/items/{itemId}/expense")
    @ResponseStatus(HttpStatus.CREATED)
    public PlanResponse registerExpense(@AuthenticationPrincipal AuthUser user, @PathVariable UUID eventId, @PathVariable UUID itemId, @Valid @RequestBody ExpenseRequest body,
            @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate occurrence) {
        return service.registerExpense(user.getId(), eventId, occurrence, itemId, body);
    }

    @PostMapping("/events/{eventId}/plan/items/{itemId}/card-purchase")
    @ResponseStatus(HttpStatus.CREATED)
    public PlanResponse registerCardPurchase(@AuthenticationPrincipal AuthUser user, @PathVariable UUID eventId, @PathVariable UUID itemId, @Valid @RequestBody CardPurchaseLinkRequest body,
            @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate occurrence) {
        return service.registerCardPurchase(user.getId(), eventId, occurrence, itemId, body);
    }

    @DeleteMapping("/events/{eventId}/plan/items/{itemId}/card-purchase")
    public PlanResponse unlinkCardPurchase(@AuthenticationPrincipal AuthUser user, @PathVariable UUID eventId, @PathVariable UUID itemId,
            @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate occurrence) {
        return service.unlinkCardPurchase(user.getId(), eventId, occurrence, itemId);
    }

    @PostMapping("/events/{eventId}/plan/copy")
    @ResponseStatus(HttpStatus.CREATED)
    public PlanResponse copyItems(@AuthenticationPrincipal AuthUser user, @PathVariable UUID eventId,
            @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate occurrence) {
        return service.copyItems(user.getId(), eventId, occurrence);
    }

    @PostMapping("/events/{eventId}/plan/reserves")
    @ResponseStatus(HttpStatus.CREATED)
    public PlanResponse addReserve(@AuthenticationPrincipal AuthUser user, @PathVariable UUID eventId, @Valid @RequestBody ReserveRequest body,
            @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate occurrence) {
        return service.addReserve(user.getId(), eventId, occurrence, body);
    }

    @DeleteMapping("/events/{eventId}/plan/reserves/{reserveId}")
    public PlanResponse deleteReserve(@AuthenticationPrincipal AuthUser user, @PathVariable UUID eventId, @PathVariable UUID reserveId,
            @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate occurrence) {
        return service.deleteReserve(user.getId(), eventId, occurrence, reserveId);
    }
}
