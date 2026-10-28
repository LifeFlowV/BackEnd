package br.com.lifeflow.debt.domain;

import br.com.lifeflow.common.money.MoneyRules;
import java.math.BigDecimal;
import java.math.MathContext;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Gera o cronograma de parcelas de uma dívida. Sem taxa: principal dividido igualmente (centavos extras nas primeiras parcelas).
 * Com taxa mensal (%): tabela Price (parcela constante), separando juros e principal; a última parcela quita o saldo.
 */
public final class DebtScheduleBuilder {

    public record Line(int number, BigDecimal principal, BigDecimal interest, LocalDate dueDate) {
        public BigDecimal total() {
            return principal.add(interest);
        }
    }

    private static final MathContext MC = new MathContext(20);

    private DebtScheduleBuilder() { }

    public static List<Line> build(BigDecimal amount, int count, BigDecimal monthlyRatePercent, LocalDate firstDue) {
        if (count < 1) throw new IllegalArgumentException("A dívida deve ter ao menos 1 parcela.");
        if (amount.signum() <= 0) throw new IllegalArgumentException("O valor da dívida deve ser positivo.");
        boolean noInterest = monthlyRatePercent == null || monthlyRatePercent.signum() == 0;
        List<Line> lines = new ArrayList<>(count);

        if (noInterest) {
            List<BigDecimal> parts = MoneyRules.splitEvenly(amount, count);
            for (int i = 0; i < count; i++) {
                lines.add(new Line(i + 1, parts.get(i), MoneyRules.round(BigDecimal.ZERO), firstDue.plusMonths(i)));
            }
            return lines;
        }

        BigDecimal rate = monthlyRatePercent.divide(BigDecimal.valueOf(100), MC);
        BigDecimal principalTotal = MoneyRules.round(amount);
        BigDecimal growth = BigDecimal.ONE.add(rate).pow(count, MC);
        BigDecimal pmt = MoneyRules.round(principalTotal.multiply(rate).multiply(growth).divide(growth.subtract(BigDecimal.ONE), MC));

        BigDecimal balance = principalTotal;
        for (int i = 1; i <= count; i++) {
            BigDecimal interest = MoneyRules.round(balance.multiply(rate));
            BigDecimal principal = (i == count) ? balance : pmt.subtract(interest);
            if (principal.signum() < 0) {
                throw new IllegalArgumentException("Taxa de juros incompatível com o número de parcelas.");
            }
            lines.add(new Line(i, principal, interest, firstDue.plusMonths(i - 1)));
            balance = balance.subtract(principal);
        }
        return lines;
    }
}
