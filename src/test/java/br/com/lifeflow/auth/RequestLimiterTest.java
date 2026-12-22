package br.com.lifeflow.auth;

import static org.junit.jupiter.api.Assertions.*;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class RequestLimiterTest {

    static class MutableClock extends Clock {
        private Instant now = Instant.parse("2026-12-22T12:00:00Z");
        void advance(Duration d) { now = now.plus(d); }
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return now; }
    }

    private final MutableClock clock = new MutableClock();
    private final RequestLimiter limiter = new RequestLimiter(2, Duration.ofHours(1), clock);

    @Test
    void permiteAteOLimiteEInformaAEspera() {
        assertEquals(0, limiter.tryAcquire("a"));
        assertEquals(0, limiter.tryAcquire("a"));
        clock.advance(Duration.ofMinutes(15));
        assertEquals(Duration.ofMinutes(45).toSeconds(), limiter.tryAcquire("a"));
        assertEquals(0, limiter.tryAcquire("b"));
    }

    @Test
    void liberaQuandoAJanelaAcaba() {
        limiter.tryAcquire("a");
        limiter.tryAcquire("a");
        assertTrue(limiter.tryAcquire("a") > 0);
        clock.advance(Duration.ofHours(1));
        assertEquals(0, limiter.tryAcquire("a"));
    }
}
