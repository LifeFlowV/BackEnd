package br.com.lifeflow.recurrence.dto;

import br.com.lifeflow.recurrence.domain.Frequency;
import br.com.lifeflow.recurrence.domain.MonthMode;
import jakarta.validation.constraints.*;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.Set;

public final class RecurrenceDtos {

    private RecurrenceDtos() { }

    /** A data inicial é a data do próprio item (tarefa, evento, obrigação). */
    public record RecurrenceRequest(
            @NotNull(message = "Informe a frequência.") Frequency frequency,
            @Min(value = 1, message = "O intervalo mínimo é 1.") @Max(value = 365, message = "O intervalo máximo é 365.") Integer interval,
            Set<DayOfWeek> weekdays, MonthMode monthMode,
            @Min(value = 1, message = "Dia entre 1 e 31.") @Max(value = 31, message = "Dia entre 1 e 31.") Integer monthDay,
            LocalDate until) { }

    public record RecurrenceResponse(Frequency frequency, int interval, Set<DayOfWeek> weekdays, MonthMode monthMode, Integer monthDay,
                                     LocalDate start, LocalDate until) { }

    /** Em itens recorrentes, qual(is) ocorrência(s) a edição/exclusão afeta. */
    public enum Scope { THIS, THIS_AND_FOLLOWING, ALL }
}
