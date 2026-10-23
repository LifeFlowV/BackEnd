package br.com.lifeflow.transaction;

import br.com.lifeflow.common.web.PageResponse;
import br.com.lifeflow.security.AuthUser;
import br.com.lifeflow.transaction.dto.*;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
public class TransactionController {

    private static final Map<String, String> SORT_FIELDS = Map.of("date", "competenceDate", "amount", "amount", "description", "description");

    private final TransactionService service;

    public TransactionController(TransactionService service) {
        this.service = service;
    }

    @GetMapping("/transactions")
    public PageResponse<TransactionResponse> list(@AuthenticationPrincipal AuthUser user,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) UUID categoryId, @RequestParam(required = false) UUID accountId,
            @RequestParam(required = false) UUID paymentMethodId, @RequestParam(required = false) TransactionStatus status,
            @RequestParam(required = false) TransactionType type, @RequestParam(required = false) UUID tagId,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "date") String sort, @RequestParam(defaultValue = "desc") String dir) {
        Sort.Direction direction = "asc".equalsIgnoreCase(dir) ? Sort.Direction.ASC : Sort.Direction.DESC;
        Sort order = Sort.by(direction, SORT_FIELDS.getOrDefault(sort, "competenceDate")).and(Sort.by(Sort.Direction.DESC, "createdAt"));
        var filter = new TransactionFilter(from, to, categoryId, accountId, paymentMethodId, status, type, tagId, q);
        return service.list(user.getId(), filter, PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100), order));
    }

    @GetMapping("/transactions/summary")
    public TransactionSummary summary(@AuthenticationPrincipal AuthUser user,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) UUID categoryId, @RequestParam(required = false) UUID accountId,
            @RequestParam(required = false) UUID paymentMethodId, @RequestParam(required = false) TransactionStatus status,
            @RequestParam(required = false) TransactionType type, @RequestParam(required = false) UUID tagId,
            @RequestParam(required = false) String q) {
        return service.summary(user.getId(), new TransactionFilter(from, to, categoryId, accountId, paymentMethodId, status, type, tagId, q));
    }

    @GetMapping("/transactions/{id}")
    public TransactionResponse get(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id) {
        return service.get(user.getId(), id);
    }

    @PostMapping("/transactions")
    @ResponseStatus(HttpStatus.CREATED)
    public TransactionResponse create(@AuthenticationPrincipal AuthUser user, @Valid @RequestBody TransactionRequest body) {
        return service.create(user.getId(), body);
    }

    @PutMapping("/transactions/{id}")
    public TransactionResponse update(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id, @Valid @RequestBody TransactionRequest body) {
        return service.update(user.getId(), id, body);
    }

    @PostMapping("/transactions/{id}/settle")
    public TransactionResponse settle(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id, @RequestBody(required = false) SettleRequest body) {
        return service.settle(user.getId(), id, body == null ? null : body.date());
    }

    @PostMapping("/transactions/{id}/cancel")
    public TransactionResponse cancel(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id) {
        return service.cancel(user.getId(), id);
    }

    @PostMapping("/transactions/{id}/reverse")
    public TransactionResponse reverse(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id, @RequestBody(required = false) SettleRequest body) {
        return service.reverse(user.getId(), id, body == null ? null : body.date());
    }

    @DeleteMapping("/transactions/{id}")
    public ResponseEntity<Void> delete(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id) {
        service.delete(user.getId(), id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/transfers")
    @ResponseStatus(HttpStatus.CREATED)
    public TransferResponse transfer(@AuthenticationPrincipal AuthUser user, @Valid @RequestBody TransferRequest body) {
        return service.transfer(user.getId(), body);
    }
}
