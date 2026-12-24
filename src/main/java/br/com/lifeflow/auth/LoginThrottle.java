package br.com.lifeflow.auth;

import br.com.lifeflow.security.RequestOrigin;

import java.time.Clock;
import java.time.Duration;
import java.util.Locale;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Bloqueio de login por senha errada.
 *
 * <p>Aparelho que já entrou nesta conta (ver {@link KnownDevice}) tem o seu próprio limite e não é afetado pelos erros
 * dos outros: senão, quem soubesse o e-mail de alguém poderia deixar o dono sempre de fora. Para os demais valem, ao
 * mesmo tempo: e-mail + cliente (rígido), e-mail + rede (para que uma rede só não chegue ao limite da conta, mesmo
 * forjando o cliente), e-mail somando todas as origens (contra quem tem muitas redes) e, somando todos os e-mails,
 * cliente e rede (contra testar a mesma senha em muitas contas). Ver {@link RequestOrigin}.
 */
@Component
public class LoginThrottle {

    private final LoginAttemptTracker byClient;
    private final LoginAttemptTracker byNetwork;
    private final LoginAttemptTracker byAccount;
    private final LoginAttemptTracker byDevice;
    private final OriginLimit allAccounts;

    public LoginThrottle(Clock clock,
                         @Value("${lifeflow.security.max-login-failures:5}") int maxPerClient,
                         @Value("${lifeflow.security.max-login-failures-per-network:10}") int maxPerNetwork,
                         @Value("${lifeflow.security.max-account-login-failures:20}") int maxPerAccount,
                         @Value("${lifeflow.security.max-failures-per-client:30}") int maxAllPerClient,
                         @Value("${lifeflow.security.max-failures-per-network:200}") int maxAllPerNetwork,
                         @Value("${lifeflow.security.login-lock-minutes:15}") long lockMinutes) {
        Duration lock = Duration.ofMinutes(lockMinutes);
        this.byClient = new LoginAttemptTracker(maxPerClient, lock, clock);
        this.byNetwork = new LoginAttemptTracker(maxPerNetwork, lock, clock);
        this.byAccount = new LoginAttemptTracker(maxPerAccount, lock, clock);
        this.byDevice = new LoginAttemptTracker(maxPerClient, lock, clock);
        this.allAccounts = OriginLimit.with(clock).perClient(maxAllPerClient, lock).perNetwork(maxAllPerNetwork, lock).build();
    }

    /** Segundos até liberar, ou 0 se o login pode ser tentado. {@code device} é nulo em aparelho desconhecido. */
    public long retryAfterSeconds(String email, RequestOrigin origin, String device) {
        String account = normalize(email);
        if (device != null) return byDevice.retryAfterIfLocked(account + "|" + device);
        long wait = Math.max(byClient.retryAfterIfLocked(account + "|" + origin.client()),
                byNetwork.retryAfterIfLocked(account + "|" + origin.network()));
        wait = Math.max(wait, byAccount.retryAfterIfLocked(account));
        return Math.max(wait, allAccounts.waitFor(origin));
    }

    public void recordFailure(String email, RequestOrigin origin, String device) {
        String account = normalize(email);
        if (device != null) {
            byDevice.recordFailure(account + "|" + device);
            return;
        }
        byClient.recordFailure(account + "|" + origin.client());
        byNetwork.recordFailure(account + "|" + origin.network());
        byAccount.recordFailure(account);
        allAccounts.count(origin);
    }

    public void recordSuccess(String email, RequestOrigin origin, String device) {
        String account = normalize(email);
        if (device != null) byDevice.recordSuccess(account + "|" + device);
        byClient.recordSuccess(account + "|" + origin.client());
    }

    /** Depois de redefinir a senha pelo e-mail, o dono da conta não deve continuar bloqueado. */
    public void clearAccount(String email) {
        String account = normalize(email);
        byAccount.recordSuccess(account);
        byClient.forgetPrefix(account + "|");
        byNetwork.forgetPrefix(account + "|");
    }

    private static String normalize(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }
}
