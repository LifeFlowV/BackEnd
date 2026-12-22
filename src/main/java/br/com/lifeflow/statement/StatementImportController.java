package br.com.lifeflow.statement;

import br.com.lifeflow.security.AuthUser;
import br.com.lifeflow.statement.dto.StatementDtos.*;
import jakarta.validation.Valid;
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

    @PostMapping
    public ImportResult importEntries(@AuthenticationPrincipal AuthUser user, @Valid @RequestBody ImportRequest body) {
        return service.importEntries(user.getId(), body);
    }
}
