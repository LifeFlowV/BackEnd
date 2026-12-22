package br.com.lifeflow.auth;

import br.com.lifeflow.common.exception.TooManyRequestsException;
import java.time.Clock;
import java.time.Duration;
import java.util.function.Supplier;
import br.com.lifeflow.common.exception.BusinessRuleException;
import org.springframework.stereotype.Component;

/**
 * Limite para ações que pedem a senha de quem já está logado (trocar a senha, excluir a conta): quem pegar uma sessão
 * aberta não pode adivinhar a senha sem limite. As duas ações dividem a mesma contagem.
 */
@Component
public class PasswordConfirmation {

    private final LoginAttemptTracker attempts;

    public PasswordConfirmation(Clock clock) {
        this.attempts = new LoginAttemptTracker(5, Duration.ofMinutes(15), clock);
    }

    /** Executa a ação; um erro no campo {@code field} conta como tentativa de senha errada. */
    public <T> T guard(String userKey, String field, Supplier<T> action) {
        long wait = attempts.isLocked(userKey) ? attempts.retryAfterSeconds(userKey) : 0;
        if (wait > 0) {
            throw new TooManyRequestsException("Muitas tentativas. Aguarde alguns minutos e tente novamente.", wait);
        }
        T result;
        try {
            result = action.get();
        } catch (BusinessRuleException e) {
            if (field.equals(e.getField())) attempts.recordFailure(userKey);
            throw e;
        }
        attempts.recordSuccess(userKey);
        return result;
    }
}
