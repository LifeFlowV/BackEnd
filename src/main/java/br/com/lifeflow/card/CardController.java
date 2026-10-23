package br.com.lifeflow.card;

import br.com.lifeflow.card.dto.CardDtos.*;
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
@RequestMapping("/api")
public class CardController {

    private final CardService service;

    public CardController(CardService service) {
        this.service = service;
    }

    @GetMapping("/credit-cards")
    public List<CardResponse> list(@AuthenticationPrincipal AuthUser user, @RequestParam(defaultValue = "false") boolean includeInactive) {
        return service.list(user.getId(), includeInactive);
    }

    @GetMapping("/credit-cards/{id}")
    public CardResponse get(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id) {
        return service.get(user.getId(), id);
    }

    @PostMapping("/credit-cards")
    @ResponseStatus(HttpStatus.CREATED)
    public CardResponse create(@AuthenticationPrincipal AuthUser user, @Valid @RequestBody CardRequest body) {
        return service.create(user.getId(), body);
    }

    @PutMapping("/credit-cards/{id}")
    public CardResponse update(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id, @Valid @RequestBody CardRequest body) {
        return service.update(user.getId(), id, body);
    }

    @PostMapping("/credit-cards/{id}/activate")
    public CardResponse activate(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id) {
        return service.setActive(user.getId(), id, true);
    }

    @PostMapping("/credit-cards/{id}/deactivate")
    public CardResponse deactivate(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id) {
        return service.setActive(user.getId(), id, false);
    }

    @GetMapping("/credit-cards/{id}/purchases")
    public List<PurchaseResponse> purchases(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id) {
        return service.listPurchases(user.getId(), id);
    }

    @PostMapping("/purchases")
    @ResponseStatus(HttpStatus.CREATED)
    public PurchaseResponse createPurchase(@AuthenticationPrincipal AuthUser user, @Valid @RequestBody PurchaseRequest body) {
        return service.createPurchase(user.getId(), body);
    }

    @PutMapping("/purchases/{id}")
    public PurchaseResponse updatePurchase(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id, @Valid @RequestBody PurchaseUpdateRequest body) {
        return service.updatePurchase(user.getId(), id, body);
    }

    @DeleteMapping("/purchases/{id}")
    public ResponseEntity<Void> deletePurchase(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id) {
        service.deletePurchase(user.getId(), id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/invoices")
    public List<InvoiceSummary> invoices(@AuthenticationPrincipal AuthUser user, @RequestParam(required = false) UUID cardId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return service.listInvoices(user.getId(), cardId, from, to);
    }

    @GetMapping("/invoices/{id}")
    public InvoiceDetail invoice(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id) {
        return service.invoiceDetail(user.getId(), id);
    }

    @PostMapping("/invoices/{id}/payments")
    @ResponseStatus(HttpStatus.CREATED)
    public InvoiceDetail pay(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id, @Valid @RequestBody PayInvoiceRequest body) {
        return service.payInvoice(user.getId(), id, body);
    }
}
