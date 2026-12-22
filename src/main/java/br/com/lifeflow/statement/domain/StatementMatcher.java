package br.com.lifeflow.statement.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.*;

/**
 * Casa linhas do extrato com o que já existe no app (mesmo sentido, mesmo valor e datas próximas). Cada linha casa com no
 * máximo um registro e cada registro com no máximo uma linha: dois cafés iguais no extrato e um só no app resultam em
 * um "já lançado" e um novo.
 */
public final class StatementMatcher {

    /** A ordem é a preferência em caso de empate. */
    public enum Kind {
        REGISTERED(3), PLANNED(10), RECURRING(10), INVOICE(15), DEBT(15);

        private final int days;

        Kind(int days) { this.days = days; }
    }

    public record Row(int index, LocalDate date, BigDecimal amount, String description) { }

    /**
     * @param amount     com sinal: positivo entra, negativo sai
     * @param dates      datas que podem bater com a do extrato (competência, liquidação, vencimento)
     * @param sameDayOnly lançamento que já veio de outro extrato: só casa na mesma data, para não engolir a compra do dia seguinte
     */
    public record Candidate(Kind kind, UUID id, BigDecimal amount, List<LocalDate> dates, String description,
                            LocalDate matchDate, boolean sameDayOnly) { }

    private record Pair(Row row, Candidate candidate, boolean similar, long distance) { }

    private StatementMatcher() { }

    public static Map<Integer, Candidate> match(List<Row> rows, List<Candidate> candidates) {
        List<Pair> pairs = new ArrayList<>();
        for (Row row : rows) {
            for (Candidate c : candidates) {
                if (row.amount().compareTo(c.amount()) != 0) continue;
                long distance = c.dates().stream().filter(Objects::nonNull)
                        .mapToLong(d -> Math.abs(ChronoUnit.DAYS.between(row.date(), d))).min().orElse(Long.MAX_VALUE);
                if (distance > (c.sameDayOnly() ? 0 : c.kind().days)) continue;
                pairs.add(new Pair(row, c, StatementText.similar(row.description(), c.description()), distance));
            }
        }
        pairs.sort(Comparator.<Pair, Boolean>comparing(p -> !p.similar())
                .thenComparing(p -> p.candidate().kind())
                .thenComparingLong(Pair::distance)
                .thenComparingInt(p -> p.row().index()));

        Map<Integer, Candidate> matches = new HashMap<>();
        Set<Candidate> used = Collections.newSetFromMap(new IdentityHashMap<>());
        for (Pair p : pairs) {
            if (matches.containsKey(p.row().index()) || used.contains(p.candidate())) continue;
            matches.put(p.row().index(), p.candidate());
            used.add(p.candidate());
        }
        return matches;
    }
}
