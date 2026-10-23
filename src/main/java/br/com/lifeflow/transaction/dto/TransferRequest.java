package br.com.lifeflow.transaction.dto;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

public record TransferRequest(
        @NotNull(message = "Informe a conta de origem.") UUID fromAccountId,
        @NotNull(message = "Informe a conta de destino.") UUID toAccountId,
        @NotNull(message = "Informe o valor.") @DecimalMin(value = "0.01", message = "O valor deve ser maior que zero.")
        @Digits(integer = 13, fraction = 2, message = "Use até 13 dígitos inteiros e 2 casas decimais.") BigDecimal amount,
        LocalDate date,
        @Size(max = 120, message = "A descrição deve ter no máximo 120 caracteres.") String description,
        @Size(max = 500, message = "As observações devem ter no máximo 500 caracteres.") String notes) {
}
