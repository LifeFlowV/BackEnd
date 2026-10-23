package br.com.lifeflow.category;

import br.com.lifeflow.category.dto.CategoryRequest;
import br.com.lifeflow.category.dto.CategoryResponse;
import br.com.lifeflow.category.dto.RestoreDefaultsResponse;
import br.com.lifeflow.security.AuthUser;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/categories")
public class CategoryController {

    private final CategoryService service;

    public CategoryController(CategoryService service) {
        this.service = service;
    }

    @GetMapping
    public List<CategoryResponse> tree(@AuthenticationPrincipal AuthUser user,
                                       @RequestParam(defaultValue = "false") boolean includeInactive) {
        return service.tree(user.getId(), includeInactive);
    }

    @GetMapping("/{id}")
    public CategoryResponse get(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id) {
        return service.get(user.getId(), id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CategoryResponse create(@AuthenticationPrincipal AuthUser user, @Valid @RequestBody CategoryRequest body) {
        return service.create(user.getId(), body);
    }

    @PutMapping("/{id}")
    public CategoryResponse update(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id,
                                   @Valid @RequestBody CategoryRequest body) {
        return service.update(user.getId(), id, body);
    }

    @PostMapping("/{id}/activate")
    public CategoryResponse activate(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id) {
        return service.setActive(user.getId(), id, true);
    }

    @PostMapping("/{id}/deactivate")
    public CategoryResponse deactivate(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id) {
        return service.setActive(user.getId(), id, false);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id) {
        service.delete(user.getId(), id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/defaults")
    public RestoreDefaultsResponse restoreDefaults(@AuthenticationPrincipal AuthUser user) {
        return new RestoreDefaultsResponse(service.restoreDefaults(user.getId()));
    }
}
