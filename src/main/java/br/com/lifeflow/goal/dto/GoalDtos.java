package br.com.lifeflow.goal.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public final class GoalDtos {

    private GoalDtos() { }

    public record GoalRequest(
            @NotBlank(message = "Informe o nome da meta.") @Size(max = 80, message = "O nome deve ter no máximo 80 caracteres.") String name,
            @NotNull(message = "Informe o valor da meta.") @DecimalMin(value = "0.01", message = "O valor deve ser maior que zero.")
            @Digits(integer = 13, fraction = 2, message = "Use até 13 dígitos inteiros e 2 casas decimais.") BigDecimal targetAmount,
            LocalDate targetDate) { }

    /** {@code amount} positivo guarda e negativo retira; {@code date} vazia usa hoje. */
    public record EntryRequest(
            @NotNull(message = "Informe o valor.")
            @Digits(integer = 13, fraction = 2, message = "Use até 13 dígitos inteiros e 2 casas decimais.") BigDecimal amount,
            LocalDate date,
            @Size(max = 120, message = "A anotação deve ter no máximo 120 caracteres.") String note) { }

    public record EntryResponse(UUID id, BigDecimal amount, LocalDate date, String note) { }

    /** {@code perMonth}: quanto guardar por mês até o prazo; nulo sem prazo, com a meta alcançada ou prazo vencido. */
    public record GoalResponse(UUID id, String name, BigDecimal targetAmount, LocalDate targetDate, BigDecimal saved,
                               BigDecimal remaining, BigDecimal perMonth, List<EntryResponse> entries) { }

    public record GoalsOverview(BigDecimal totalTarget, BigDecimal totalSaved, List<GoalResponse> goals) { }
}
