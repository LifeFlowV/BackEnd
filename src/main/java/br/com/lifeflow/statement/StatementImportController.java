package br.com.lifeflow.statement;

import br.com.lifeflow.security.AuthUser;
import br.com.lifeflow.statement.dto.StatementDtos.*;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/imports")
public class StatementImportController {

    private final StatementImportService service;

    public StatementImportController(StatementImportService service) {
        this.service = service;
    }

    /** Só consulta: diz o que de cada linha já existe. Nada é gravado. */
    @PostMapping("/preview")
    public Preview preview(@AuthenticationPrincipal AuthUser user, @Valid @RequestBody PreviewRequest body) {
        return service.preview(user.getId(), body);
    }

    /** Importações recentes, com o que acontece se cada uma for desfeita. */
    @GetMapping
    public List<ImportSummary> recent(@AuthenticationPrincipal AuthUser user) {
        return service.recent(user.getId());
    }

    @PostMapping("/{id}/undo")
    public UndoResult undo(@AuthenticationPrincipal AuthUser user, @PathVariable UUID id) {
        return service.undo(user.getId(), id);
    }

    @PostMapping
    public ImportResult importEntries(@AuthenticationPrincipal AuthUser user, @Valid @RequestBody ImportRequest body) {
        return service.importEntries(user.getId(), body);
    }
}
