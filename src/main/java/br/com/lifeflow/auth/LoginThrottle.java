package br.com.lifeflow.auth;

import java.time.Clock;
import java.time.Duration;
import java.util.Locale;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Bloqueio de login em duas camadas: por e-mail e origem (rígido) e por e-mail somando todas as origens (folgado).
 * A segunda existe porque o endereço de origem vem do cabeçalho X-Forwarded-For, que o cliente pode forjar.
 */
@Component
public class LoginThrottle {

    private final LoginAttemptTracker byOrigin;
    private final LoginAttemptTracker byAccount;

    public LoginThrottle(Clock clock,
                         @Value("${lifeflow.security.max-login-failures:5}") int maxPerOrigin,
                         @Value("${lifeflow.security.max-account-login-failures:20}") int maxPerAccount,
                         @Value("${lifeflow.security.login-lock-minutes:15}") long lockMinutes) {
        this.byOrigin = new LoginAttemptTracker(maxPerOrigin, Duration.ofMinutes(lockMinutes), clock);
        this.byAccount = new LoginAttemptTracker(maxPerAccount, Duration.ofMinutes(lockMinutes), clock);
    }

    /** Segundos até liberar, ou 0 se o login pode ser tentado. */
    public long retryAfterSeconds(String email, String origin) {
        String account = normalize(email);
        String key = account + "|" + origin;
        long wait = byOrigin.isLocked(key) ? byOrigin.retryAfterSeconds(key) : 0;
        return byAccount.isLocked(account) ? Math.max(wait, byAccount.retryAfterSeconds(account)) : wait;
    }

    public void recordFailure(String email, String origin) {
        String account = normalize(email);
        byOrigin.recordFailure(account + "|" + origin);
        byAccount.recordFailure(account);
    }

    public void recordSuccess(String email, String origin) {
        byOrigin.recordSuccess(normalize(email) + "|" + origin);
    }

    /** Depois de redefinir a senha pelo e-mail, o dono da conta não deve continuar bloqueado. */
    public void clearAccount(String email) {
        String account = normalize(email);
        byAccount.recordSuccess(account);
        byOrigin.forgetPrefix(account + "|");
    }

    private static String normalize(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }
}
