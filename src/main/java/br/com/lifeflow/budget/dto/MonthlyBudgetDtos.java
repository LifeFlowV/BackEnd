package br.com.lifeflow.budget.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Digits;
import java.math.BigDecimal;
import java.util.UUID;

public final class MonthlyBudgetDtos {
    private MonthlyBudgetDtos() { }

    public record BudgetRequest(
            @NotNull(message = "Informe a categoria.") UUID categoryId,
            @NotNull(message = "Informe o mês.") @Pattern(regexp = "^\\d{4}-(0[1-9]|1[0-2])$", message = "Use o formato AAAA-MM.") String month,
            @NotNull(message = "Informe o limite.") @DecimalMin(value = "0.01", message = "O limite deve ser maior que zero.")
            @Digits(integer = 13, fraction = 2, message = "Use no máximo duas casas decimais.") BigDecimal limitAmount) { }

    public record BudgetResponse(UUID id, UUID categoryId, String categoryName, String month, BigDecimal limitAmount,
                                 BigDecimal spentAmount, BigDecimal remainingAmount, BigDecimal percentageUsed,
                                 String status) { }
}
