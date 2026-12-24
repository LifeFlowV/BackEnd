package br.com.lifeflow.auth;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;

/** Limite simples por janela fixa e por chave. Em memória, adequado a uma única instância. */
public class RequestLimiter {

    private record Window(Instant start, int count) { }

    private final int max;
    private final Duration window;
    private final Clock clock;
    private final ConcurrentHashMap<String, Window> windows = new ConcurrentHashMap<>();

    public RequestLimiter(int max, Duration window, Clock clock) {
        this.max = max;
        this.window = window;
        this.clock = clock;
    }

    /** Quantos segundos faltam para a chave ser liberada (0 se pode tentar). Não registra nada. */
    public long waitFor(String key) {
        Instant now = clock.instant();
        Window current = windows.get(key);
        if (current == null || !current.start().plus(window).isAfter(now) || current.count() < max) return 0;
        return Math.max(1, Duration.between(now, current.start().plus(window)).toSeconds());
    }

    /** Registra uma tentativa. Devolve 0 se permitida, ou quantos segundos faltam para liberar. */
    public long tryAcquire(String key) {
        Instant now = clock.instant();
        if (windows.size() > 10_000) {
            windows.values().removeIf(w -> !w.start().plus(window).isAfter(now));
        }
        Window current = windows.compute(key, (k, old) -> old == null || !old.start().plus(window).isAfter(now)
                ? new Window(now, 1)
                : new Window(old.start(), Math.min(old.count() + 1, max + 1)));
        return current.count() <= max ? 0 : Math.max(1, Duration.between(now, current.start().plus(window)).toSeconds());
    }
}
