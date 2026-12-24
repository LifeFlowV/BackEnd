package br.com.lifeflow.auth;

import br.com.lifeflow.security.RequestOrigin;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;

/**
 * Limite de cadastros. Folgado o bastante para um grupo na mesma rede Wi-Fi, baixo o bastante para um robô não encher
 * o banco gratuito. O total do dia é a última barreira contra quem usa muitas redes.
 */
@Component
public class SignupLimit {

    private final OriginLimit limit;

    public SignupLimit(Clock clock,
                       @Value("${lifeflow.signup.max-per-client-per-hour:15}") int perClient,
                       @Value("${lifeflow.signup.max-per-client-per-day:30}") int perClientPerDay,
                       @Value("${lifeflow.signup.max-per-network-per-hour:60}") int perNetwork,
                       @Value("${lifeflow.signup.max-per-day:200}") int perDay) {
        this.limit = OriginLimit.with(clock)
                .perClient(perClient, Duration.ofHours(1))
                .perClient(perClientPerDay, Duration.ofDays(1))
                .perNetwork(perNetwork, Duration.ofHours(1))
                .total(perDay, Duration.ofDays(1))
                .build();
    }

    public long tryAcquire(RequestOrigin origin) {
        return limit.tryAcquire(origin);
    }
}
