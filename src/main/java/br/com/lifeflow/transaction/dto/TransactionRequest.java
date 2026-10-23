package br.com.lifeflow.transaction.dto;

import br.com.lifeflow.transaction.TransactionType;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Set;
import java.util.UUID;

/**
 * Receita ou despesa. {@code settled=false} cria uma movimentação PLANEJADA (vence em {@code dueDate}, padrão = competência);
 * {@code settled=true} registra como efetivada em {@code settledDate} (padrão = hoje).
 */
public record TransactionRequest(
        @NotNull(message = "Informe o tipo.") TransactionType type,
        @NotBlank(message = "Informe a descrição.") @Size(max = 120, message = "A descrição deve ter no máximo 120 caracteres.") String description,
        @NotNull(message = "Informe o valor.") @DecimalMin(value = "0.01", message = "O valor deve ser maior que zero.")
        @Digits(integer = 13, fraction = 2, message = "Use até 13 dígitos inteiros e 2 casas decimais.") BigDecimal amount,
        @NotNull(message = "Informe a data de competência.") LocalDate competenceDate,
        LocalDate dueDate,
        @NotNull(message = "Informe a conta.") UUID accountId,
        UUID categoryId,
        UUID paymentMethodId,
        boolean settled,
        LocalDate settledDate,
        @Size(max = 500, message = "As observações devem ter no máximo 500 caracteres.") String notes,
        Set<UUID> tagIds) {
}
