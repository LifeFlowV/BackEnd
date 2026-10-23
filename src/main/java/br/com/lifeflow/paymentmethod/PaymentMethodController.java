package br.com.lifeflow.paymentmethod;

import br.com.lifeflow.paymentmethod.dto.PaymentMethodRequest;
import br.com.lifeflow.paymentmethod.dto.PaymentMethodResponse;
import br.com.lifeflow.security.AuthUser;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/payment-methods")
public class PaymentMethodController {

    private final PaymentMethodService service;

    public PaymentMethodController(PaymentMethodService service) {
        this.service = service;
    }

    @GetMapping
    public List<PaymentMethodResponse> list(@AuthenticationPrincipal AuthUser user,
                                            @RequestParam(defaultValue = "false") boolean includeInactive) {
        return service.list(user.getId(), includeInactive);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public PaymentMethodResponse create(@AuthenticationPrincipal AuthUser user, @Valid @RequestBody PaymentMethodRequest body) {
        return service.create(user.getId(), body);
    }

    @PutMapping("/{id}")
    public PaymentMethodResponse update(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id,
                                        @Valid @RequestBody PaymentMethodRequest body) {
        return service.update(user.getId(), id, body);
    }

    @PostMapping("/{id}/activate")
    public PaymentMethodResponse activate(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id) {
        return service.setActive(user.getId(), id, true);
    }

    @PostMapping("/{id}/deactivate")
    public PaymentMethodResponse deactivate(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id) {
        return service.setActive(user.getId(), id, false);
    }
}
