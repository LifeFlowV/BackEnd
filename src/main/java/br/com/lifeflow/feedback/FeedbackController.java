package br.com.lifeflow.feedback;

import br.com.lifeflow.auth.RequestLimiter;
import br.com.lifeflow.common.exception.TooManyRequestsException;
import br.com.lifeflow.security.AuthUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Clock;
import java.time.Duration;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

/**
 * Botão "Enviar opinião". O app só grava; quem cuida do app lê direto na tabela {@code feedback} do banco.
 */
@RestController
@RequestMapping("/api/feedback")
public class FeedbackController {

    private final FeedbackRepository feedback;
    private final RequestLimiter limiter;

    public FeedbackController(FeedbackRepository feedback, Clock clock) {
        this.feedback = feedback;
        this.limiter = new RequestLimiter(20, Duration.ofHours(1), clock);
    }

    public record FeedbackRequest(
            @NotBlank(message = "Escreva sua opinião.")
            @Size(max = 2000, message = "Use no máximo 2.000 caracteres.") String message,
            @Size(max = 200, message = "Nome de tela muito longo.") String page) { }

    @PostMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void send(@AuthenticationPrincipal AuthUser user, @Valid @RequestBody FeedbackRequest body) {
        long wait = limiter.tryAcquire(user.getId().toString());
        if (wait > 0) {
            throw new TooManyRequestsException("Muitas mensagens seguidas. Aguarde um pouco e tente novamente.", wait);
        }
        feedback.save(new Feedback(user.getId(), body.message().strip(), body.page()));
    }
}
