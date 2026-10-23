package br.com.lifeflow.account;

import br.com.lifeflow.account.dto.AccountRequest;
import br.com.lifeflow.account.dto.AccountResponse;
import br.com.lifeflow.security.AuthUser;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/accounts")
public class AccountController {

    private final AccountService service;

    public AccountController(AccountService service) {
        this.service = service;
    }

    @GetMapping
    public List<AccountResponse> list(@AuthenticationPrincipal AuthUser user,
                                      @RequestParam(defaultValue = "false") boolean includeArchived) {
        return service.list(user.getId(), includeArchived);
    }

    @GetMapping("/{id}")
    public AccountResponse get(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id) {
        return service.get(user.getId(), id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public AccountResponse create(@AuthenticationPrincipal AuthUser user, @Valid @RequestBody AccountRequest body) {
        return service.create(user.getId(), body);
    }

    @PutMapping("/{id}")
    public AccountResponse update(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id,
                                  @Valid @RequestBody AccountRequest body) {
        return service.update(user.getId(), id, body);
    }

    @PostMapping("/{id}/archive")
    public AccountResponse archive(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id) {
        return service.setArchived(user.getId(), id, true);
    }

    @PostMapping("/{id}/unarchive")
    public AccountResponse unarchive(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id) {
        return service.setArchived(user.getId(), id, false);
    }
}
