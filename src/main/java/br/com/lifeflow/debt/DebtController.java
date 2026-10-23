package br.com.lifeflow.debt;

import br.com.lifeflow.debt.dto.DebtDtos.*;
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
@RequestMapping("/api/debts")
public class DebtController {

    private final DebtService service;

    public DebtController(DebtService service) {
        this.service = service;
    }

    @GetMapping
    public List<DebtResponse> list(@AuthenticationPrincipal AuthUser user) {
        return service.list(user.getId());
    }

    @GetMapping("/summary")
    public DebtSummary summary(@AuthenticationPrincipal AuthUser user, @RequestParam(defaultValue = "12") int months) {
        return service.summary(user.getId(), Math.min(Math.max(months, 1), 60));
    }

    @GetMapping("/installments")
    public List<InstallmentView> installments(@AuthenticationPrincipal AuthUser user,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return service.installmentsBetween(user.getId(), from, to);
    }

    @GetMapping("/{id}")
    public DebtResponse get(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id) {
        return service.get(user.getId(), id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public DebtResponse create(@AuthenticationPrincipal AuthUser user, @Valid @RequestBody DebtRequest body) {
        return service.create(user.getId(), body);
    }

    @PutMapping("/{id}")
    public DebtResponse update(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id, @Valid @RequestBody DebtUpdateRequest body) {
        return service.update(user.getId(), id, body);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id) {
        service.delete(user.getId(), id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/installments/{id}/payments")
    @ResponseStatus(HttpStatus.CREATED)
    public DebtResponse pay(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id, @Valid @RequestBody PayInstallmentRequest body) {
        return service.pay(user.getId(), id, body);
    }
}
