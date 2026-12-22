package br.com.lifeflow.eventplan.domain;

import br.com.lifeflow.common.money.MoneyRules;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/**
 * Contas do planejamento de um evento.
 * <ul>
 *   <li>estimado: itens que contam (sem grupo, ou a alternativa escolhida);</li>
 *   <li>pago: despesas liquidadas registradas a partir dos itens;</li>
 *   <li>em aberto: estimativa dos itens que contam e ainda não foram pagos;</li>
 *   <li>guardado (held): reserva menos o que já foi pago, pois o pago já saiu do saldo da conta;</li>
 *   <li>falta guardar: em aberto menos o guardado.</li>
 * </ul>
 * Evento encerrado (realizado, não realizado ou cancelado) libera a reserva e não pede mais dinheiro.
 */
public record PlanTotals(BigDecimal estimated, BigDecimal paid, BigDecimal reserved, BigDecimal outstanding, BigDecimal held,
                         BigDecimal toReserve, BigDecimal perWeek) {

    private static final BigDecimal ZERO = BigDecimal.ZERO.setScale(MoneyRules.SCALE);

    /** @param paid valor da despesa liquidada deste item, ou {@code null} se ainda não foi pago. */
    public record Line(BigDecimal amount, boolean counted, BigDecimal paid) { }

    public static PlanTotals of(List<Line> lines, BigDecimal reservedSum, boolean active, long daysUntil) {
        BigDecimal estimated = ZERO, paid = ZERO, outstanding = ZERO;
        for (Line line : lines) {
            if (line.counted()) {
                estimated = estimated.add(line.amount());
                if (line.paid() == null) outstanding = outstanding.add(line.amount());
            }
            if (line.paid() != null) paid = paid.add(line.paid());
        }
        BigDecimal reserved = MoneyRules.round(reservedSum);
        BigDecimal held = active ? reserved.subtract(paid).max(ZERO) : ZERO;
        BigDecimal toReserve = active ? outstanding.subtract(held).max(ZERO) : ZERO;
        return new PlanTotals(estimated, paid, reserved, outstanding, held, toReserve, perWeek(toReserve, daysUntil));
    }

    /** Quanto guardar por semana até a véspera; {@code null} quando não há prazo ou nada falta. */
    private static BigDecimal perWeek(BigDecimal toReserve, long daysUntil) {
        if (toReserve.signum() <= 0 || daysUntil <= 0) return null;
        long weeks = (daysUntil + 6) / 7;
        return toReserve.divide(BigDecimal.valueOf(weeks), MoneyRules.SCALE, RoundingMode.CEILING);
    }
}
