package br.com.lifeflow.common.money;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

/**
 * Política monetária única do sistema (ver docs/decisoes.md, ADR-004):
 * escala 2, arredondamento HALF_UP, nunca float/double.
 */
public final class MoneyRules {

    public static final int SCALE = 2;
    public static final RoundingMode ROUNDING = RoundingMode.HALF_UP;

    private MoneyRules() { }

    public static BigDecimal round(BigDecimal value) {
        return value.setScale(SCALE, ROUNDING);
    }

    /** Divide o total em N partes, distribuindo centavos extras desde a primeira parcela. */
    public static List<BigDecimal> splitEvenly(BigDecimal total, int parts) {
        if (parts < 1) {
            throw new IllegalArgumentException("A quantidade de partes deve ser ao menos 1.");
        }
        if (total.signum() <= 0) {
            throw new IllegalArgumentException("O valor total deve ser positivo.");
        }
        BigDecimal rounded = round(total);
        long cents = rounded.movePointRight(SCALE).longValueExact();
        long baseCents = cents / parts;
        long extraCents = cents % parts;
        List<BigDecimal> result = new ArrayList<>(parts);
        for (int i = 0; i < parts; i++) {
            long partCents = baseCents + (i < extraCents ? 1 : 0);
            result.add(BigDecimal.valueOf(partCents, SCALE));
        }
        return result;
    }
}
