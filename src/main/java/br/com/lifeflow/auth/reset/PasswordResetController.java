package br.com.lifeflow.auth.reset;

import br.com.lifeflow.auth.RequestLimiter;
import br.com.lifeflow.auth.dto.ForgotPasswordRequest;
import br.com.lifeflow.auth.dto.ResetPasswordRequest;
import br.com.lifeflow.common.exception.ServiceUnavailableException;
import br.com.lifeflow.common.exception.TooManyRequestsException;
import br.com.lifeflow.security.AuthUser;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.time.Clock;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth/password")
public class PasswordResetController {

    private final PasswordResetService service;
    private final RequestLimiter requestsByOrigin;

    public PasswordResetController(PasswordResetService service, Clock clock,
                                   @Value("${lifeflow.password-reset.max-requests-per-origin-per-hour:20}") int maxPerOrigin) {
        this.service = service;
        this.requestsByOrigin = new RequestLimiter(maxPerOrigin, Duration.ofHours(1), clock);
    }

    /** Responde 202 exista ou não a conta. */
    @PostMapping("/forgot")
    public ResponseEntity<Void> forgot(@Valid @RequestBody ForgotPasswordRequest body, HttpServletRequest request) {
        if (!service.isAvailable()) {
            throw new ServiceUnavailableException("A recuperação de senha por e-mail ainda não está ativada neste servidor.");
        }
        long wait = requestsByOrigin.tryAcquire(request.getRemoteAddr());
        if (wait > 0) {
            throw new TooManyRequestsException("Muitos pedidos. Aguarde um pouco e tente novamente.", wait);
        }
        service.request(body.email());
        return ResponseEntity.accepted().build();
    }

    @PostMapping("/reset")
    public ResponseEntity<Void> reset(@Valid @RequestBody ResetPasswordRequest body, @AuthenticationPrincipal AuthUser current,
                                      HttpServletRequest request, HttpServletResponse response) {
        String email = service.reset(body.token(), body.newPassword());
        if (current != null && current.getUsername().equalsIgnoreCase(email)) {
            new SecurityContextLogoutHandler().logout(request, response, null);
        }
        return ResponseEntity.noContent().build();
    }
}
