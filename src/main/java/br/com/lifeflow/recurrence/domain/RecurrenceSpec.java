package br.com.lifeflow.recurrence.domain;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.Set;

/**
 * Regra de recorrência. {@code interval} >= 1. Em WEEKLY, {@code weekdays} vazio usa o dia da semana da data inicial.
 * Em MONTHLY, {@code monthDay} nulo usa o dia da data inicial. {@code until} nulo = sem fim.
 */
public record RecurrenceSpec(Frequency frequency, int interval, Set<DayOfWeek> weekdays, MonthMode monthMode,
                             Integer monthDay, LocalDate start, LocalDate until) {

    public RecurrenceSpec {
        if (interval < 1) throw new IllegalArgumentException("O intervalo deve ser ao menos 1.");
        if (until != null && until.isBefore(start)) throw new IllegalArgumentException("A data final não pode ser anterior à inicial.");
        if (monthDay != null && (monthDay < 1 || monthDay > 31)) throw new IllegalArgumentException("Dia do mês inválido.");
        weekdays = weekdays == null ? Set.of() : Set.copyOf(weekdays);
        monthMode = monthMode == null ? MonthMode.DAY_OF_MONTH : monthMode;
    }

    public RecurrenceSpec withUntil(LocalDate newUntil) {
        return new RecurrenceSpec(frequency, interval, weekdays, monthMode, monthDay, start, newUntil);
    }

    public RecurrenceSpec withStart(LocalDate newStart) {
        return new RecurrenceSpec(frequency, interval, weekdays, monthMode, monthDay, newStart, until);
    }
}
