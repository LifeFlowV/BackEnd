package br.com.lifeflow.budget;

import br.com.lifeflow.budget.dto.MonthlyBudgetDtos.BudgetRequest;
import br.com.lifeflow.budget.dto.MonthlyBudgetDtos.BudgetResponse;
import br.com.lifeflow.security.AuthUser;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/budgets")
public class MonthlyBudgetController {
    private final MonthlyBudgetService service;

    public MonthlyBudgetController(MonthlyBudgetService service) { this.service = service; }

    @GetMapping
    public List<BudgetResponse> list(@AuthenticationPrincipal AuthUser user, @RequestParam String month) {
        return service.list(user.getId(), month);
    }

    @PutMapping
    public BudgetResponse save(@AuthenticationPrincipal AuthUser user, @Valid @RequestBody BudgetRequest request) {
        return service.save(user.getId(), request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id) {
        service.delete(user.getId(), id);
    }
}
