package br.com.lifeflow.auth;

import static org.junit.jupiter.api.Assertions.*;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class LoginAttemptTrackerTest {

    /** Relógio controlável para simular a passagem do tempo. */
    static class MutableClock extends Clock {
        private Instant now = Instant.parse("2026-10-19T12:00:00Z");
        void advance(Duration d) { now = now.plus(d); }
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return now; }
    }

    private final MutableClock clock = new MutableClock();
    private final LoginAttemptTracker tracker = new LoginAttemptTracker(5, Duration.ofMinutes(15), clock);

    @Test
    void bloqueiaNaQuintaFalhaConsecutiva() {
        for (int i = 0; i < 4; i++) tracker.recordFailure("a@x.com|1.1.1.1");
        assertFalse(tracker.isLocked("a@x.com|1.1.1.1"));
        tracker.recordFailure("a@x.com|1.1.1.1");
        assertTrue(tracker.isLocked("a@x.com|1.1.1.1"));
        assertTrue(tracker.retryAfterSeconds("a@x.com|1.1.1.1") > 0);
    }

    @Test
    void desbloqueiaDepoisDoTempo() {
        for (int i = 0; i < 5; i++) tracker.recordFailure("k");
        clock.advance(Duration.ofMinutes(16));
        assertFalse(tracker.isLocked("k"));
    }

    @Test
    void sucessoZeraAContagem() {
        for (int i = 0; i < 4; i++) tracker.recordFailure("k");
        tracker.recordSuccess("k");
        tracker.recordFailure("k");
        assertFalse(tracker.isLocked("k"));
    }

    @Test
    void falhasAntigasNaoAcumulam() {
        for (int i = 0; i < 4; i++) tracker.recordFailure("k");
        clock.advance(Duration.ofMinutes(20));
        tracker.recordFailure("k");
        assertFalse(tracker.isLocked("k"));
    }

    @Test
    void chavesSaoIndependentes() {
        for (int i = 0; i < 5; i++) tracker.recordFailure("a");
        assertTrue(tracker.isLocked("a"));
        assertFalse(tracker.isLocked("b"));
    }
}
