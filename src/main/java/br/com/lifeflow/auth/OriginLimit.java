package br.com.lifeflow.auth;

import br.com.lifeflow.security.RequestOrigin;

import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.function.Function;

/**
 * Vários limites ao mesmo tempo (por cliente, por rede, no total). Um pedido recusado não conta em nenhum deles: assim
 * quem insiste depois de barrado não gasta a cota de quem divide a mesma rede.
 */
public class OriginLimit {

    private record Rule(RequestLimiter limiter, Function<RequestOrigin, String> key) { }

    private final List<Rule> rules;

    private OriginLimit(List<Rule> rules) {
        this.rules = rules;
    }

    public static Builder with(Clock clock) {
        return new Builder(clock);
    }

    /** Segundos até liberar, ou 0 se está liberado. Não conta nada. */
    public synchronized long waitFor(RequestOrigin origin) {
        return rules.stream().mapToLong(r -> r.limiter().waitFor(r.key().apply(origin))).max().orElse(0);
    }

    public synchronized void count(RequestOrigin origin) {
        rules.forEach(r -> r.limiter().tryAcquire(r.key().apply(origin)));
    }

    /** Conta só se todos os limites deixam passar; devolve 0 nesse caso, ou quantos segundos faltam. */
    public synchronized long tryAcquire(RequestOrigin origin) {
        long wait = waitFor(origin);
        if (wait == 0) count(origin);
        return wait;
    }

    public static class Builder {

        private final Clock clock;
        private final java.util.ArrayList<Rule> rules = new java.util.ArrayList<>();

        private Builder(Clock clock) {
            this.clock = clock;
        }

        public Builder perClient(int max, Duration window) {
            return add(max, window, RequestOrigin::client);
        }

        public Builder perNetwork(int max, Duration window) {
            return add(max, window, RequestOrigin::network);
        }

        public Builder total(int max, Duration window) {
            return add(max, window, origin -> "");
        }

        private Builder add(int max, Duration window, Function<RequestOrigin, String> key) {
            rules.add(new Rule(new RequestLimiter(max, window, clock), key));
            return this;
        }

        public OriginLimit build() {
            return new OriginLimit(List.copyOf(rules));
        }
    }
}
