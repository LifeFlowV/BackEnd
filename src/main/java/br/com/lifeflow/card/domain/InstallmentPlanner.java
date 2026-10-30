package br.com.lifeflow.card.domain;

import br.com.lifeflow.common.money.MoneyRules;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;

/**
 * Regras de fatura do cartão (puras, sem framework). Compra até o dia de fechamento (inclusive) entra na fatura que
 * fecha neste mês; depois, na seguinte. A parcela n vai para a fatura n-1 meses depois. Dias inexistentes (29-31)
 * usam o último dia do mês. Se a data efetiva de vencimento não é posterior à de fechamento, a fatura vence no mês seguinte.
 */
public final class InstallmentPlanner {

    public record Slot(int number, BigDecimal amount, LocalDate closingDate, LocalDate dueDate) { }

    private InstallmentPlanner() { }

    static LocalDate clamp(YearMonth month, int day) {
        return month.atDay(Math.min(day, month.lengthOfMonth()));
    }

    /** Mês de fechamento da fatura que recebe uma compra feita na data informada. */
    public static YearMonth closingMonthFor(LocalDate purchaseDate, int closingDay) {
        YearMonth month = YearMonth.from(purchaseDate);
        int effectiveClosing = Math.min(closingDay, month.lengthOfMonth());
        return purchaseDate.getDayOfMonth() > effectiveClosing ? month.plusMonths(1) : month;
    }

    public static LocalDate closingDate(YearMonth closingMonth, int closingDay) {
        return clamp(closingMonth, closingDay);
    }

    public static LocalDate dueDate(YearMonth closingMonth, int closingDay, int dueDay) {
        LocalDate dueInClosingMonth = clamp(closingMonth, dueDay);
        return dueInClosingMonth.isAfter(closingDate(closingMonth, closingDay))
                ? dueInClosingMonth : clamp(closingMonth.plusMonths(1), dueDay);
    }

    public static List<Slot> plan(BigDecimal total, int count, LocalDate purchaseDate, int closingDay, int dueDay) {
        if (closingDay < 1 || closingDay > 31 || dueDay < 1 || dueDay > 31) {
            throw new IllegalArgumentException("Dias de fechamento e vencimento devem estar entre 1 e 31.");
        }
        List<BigDecimal> amounts = MoneyRules.splitEvenly(total, count);
        YearMonth first = closingMonthFor(purchaseDate, closingDay);
        List<Slot> slots = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            YearMonth month = first.plusMonths(i);
            slots.add(new Slot(i + 1, amounts.get(i), closingDate(month, closingDay), dueDate(month, closingDay, dueDay)));
        }
        return slots;
    }
}
