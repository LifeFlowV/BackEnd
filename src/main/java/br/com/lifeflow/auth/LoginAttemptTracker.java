package br.com.lifeflow.auth;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;

/** Limita tentativas de login por chave (e-mail + origem). Em memória, adequado a uma única instância. */
public class LoginAttemptTracker {

    private record State(int failures, Instant lastFailure, Instant lockedUntil) { }

    private final int maxFailures;
    private final Duration lockDuration;
    private final Clock clock;
    private final ConcurrentHashMap<String, State> states = new ConcurrentHashMap<>();

    public LoginAttemptTracker(int maxFailures, Duration lockDuration, Clock clock) {
        this.maxFailures = maxFailures;
        this.lockDuration = lockDuration;
        this.clock = clock;
    }

    public boolean isLocked(String key) {
        State s = states.get(key);
        return s != null && s.lockedUntil() != null && s.lockedUntil().isAfter(clock.instant());
    }

    public long retryAfterSeconds(String key) {
        State s = states.get(key);
        if (s == null || s.lockedUntil() == null) return 0;
        return Math.max(0, Duration.between(clock.instant(), s.lockedUntil()).toSeconds() + 1);
    }

    public long retryAfterIfLocked(String key) {
        return isLocked(key) ? retryAfterSeconds(key) : 0;
    }

    public void recordFailure(String key) {
        Instant now = clock.instant();
        if (states.size() > 10_000) {
            states.entrySet().removeIf(e -> e.getValue().lastFailure().plus(lockDuration).isBefore(now));
        }
        states.compute(key, (k, old) -> {
            int failures = (old == null || old.lastFailure().plus(lockDuration).isBefore(now)) ? 1 : old.failures() + 1;
            Instant lockedUntil = failures >= maxFailures ? now.plus(lockDuration) : null;
            return new State(failures, now, lockedUntil);
        });
    }

    public void recordSuccess(String key) {
        states.remove(key);
    }

    public void forgetPrefix(String prefix) {
        states.keySet().removeIf(key -> key.startsWith(prefix));
    }
}
