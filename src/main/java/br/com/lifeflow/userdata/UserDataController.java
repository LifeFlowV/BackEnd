package br.com.lifeflow.userdata;

import br.com.lifeflow.auth.PasswordConfirmation;
import br.com.lifeflow.google.GoogleService;
import br.com.lifeflow.security.AuthUser;
import br.com.lifeflow.security.SessionRevoker;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Clock;
import java.time.LocalDate;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/user-data")
public class UserDataController {

    private final UserDataService service;
    private final PasswordConfirmation confirmation;
    private final SessionRevoker sessions;
    private final GoogleService google;
    private final Clock clock;

    public UserDataController(UserDataService service, PasswordConfirmation confirmation, SessionRevoker sessions,
                              GoogleService google, Clock clock) {
        this.google = google;
        this.service = service;
        this.confirmation = confirmation;
        this.sessions = sessions;
        this.clock = clock;
    }

    public record DeleteRequest(@NotBlank(message = "Informe sua senha.") @Size(max = 200, message = "Senha muito longa.") String password) { }

    /** Cópia de tudo o que a pessoa registrou, em um arquivo JSON. */
    @GetMapping("/export")
    public ResponseEntity<UserDataService.Export> export(@AuthenticationPrincipal AuthUser user) {
        String file = "cronograna-dados-" + LocalDate.now(clock) + ".json";
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(file).build().toString())
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(service.export(user.getId()));
    }

    /** Exclui a conta. Pede a senha de novo; não tem volta. */
    @PostMapping("/delete")
    public ResponseEntity<Void> delete(@AuthenticationPrincipal AuthUser user, @Valid @RequestBody DeleteRequest body,
                                       HttpServletRequest request, HttpServletResponse response) {
        String googleToken = google.token(user.getId());
        String email = confirmation.guard(user.getId().toString(), "password", () -> service.delete(user.getId(), body.password()));
        google.revoke(googleToken);
        sessions.revokeAll(email);
        new SecurityContextLogoutHandler().logout(request, response, null);
        return ResponseEntity.noContent().build();
    }
}
