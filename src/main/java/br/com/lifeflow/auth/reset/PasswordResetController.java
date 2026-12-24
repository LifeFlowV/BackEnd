package br.com.lifeflow.auth.reset;

import br.com.lifeflow.auth.OriginLimit;
import br.com.lifeflow.security.RequestOrigin;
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
    private final OriginLimit requests;

    public PasswordResetController(PasswordResetService service, Clock clock,
                                   @Value("${lifeflow.password-reset.max-requests-per-origin-per-hour:5}") int perClientHour,
                                   @Value("${lifeflow.password-reset.max-requests-per-origin-per-day:10}") int perClientDay,
                                   @Value("${lifeflow.password-reset.max-requests-per-network-per-hour:20}") int perNetworkHour,
                                   @Value("${lifeflow.password-reset.max-requests-per-network-per-day:30}") int perNetworkDay) {
        this.service = service;
        this.requests = OriginLimit.with(clock)
                .perClient(perClientHour, Duration.ofHours(1))
                .perClient(perClientDay, Duration.ofDays(1))
                .perNetwork(perNetworkHour, Duration.ofHours(1))
                .perNetwork(perNetworkDay, Duration.ofDays(1))
                .build();
    }

    /** Responde 202 exista ou não a conta. */
    @PostMapping("/forgot")
    public ResponseEntity<Void> forgot(@Valid @RequestBody ForgotPasswordRequest body, HttpServletRequest request) {
        if (!service.isAvailable()) {
            throw new ServiceUnavailableException("A recuperação de senha por e-mail ainda não está ativada neste servidor.");
        }
        long wait = requests.tryAcquire(RequestOrigin.of(request));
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
