package br.com.lifeflow.auth;

import br.com.lifeflow.security.RequestOrigin;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

class SignupLimitTest {

    private final RequestLimiterTest.MutableClock clock = new RequestLimiterTest.MutableClock();
    private final SignupLimit limit = new SignupLimit(clock, 15, 30, 60, 200);

    @Test
    void umaPessoaSoNaoGastaACotaDeCadastrosDoDia() {
        RequestOrigin insistent = new RequestOrigin("203.0.113.7", "203.0.113.7");

        int accepted = 0;
        for (int hour = 0; hour < 20; hour++) {
            for (int i = 0; i < 20; i++) if (limit.tryAcquire(insistent) == 0) accepted++;
            clock.advance(Duration.ofHours(1));
        }

        assertThat(accepted).isEqualTo(30);
        assertThat(limit.tryAcquire(new RequestOrigin("198.51.100.4", "198.51.100.4"))).isZero();
    }
}
