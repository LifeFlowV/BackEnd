package br.com.lifeflow.recurring.dto;

import br.com.lifeflow.recurrence.dto.RecurrenceDtos.RecurrenceRequest;
import br.com.lifeflow.recurrence.dto.RecurrenceDtos.RecurrenceResponse;
import br.com.lifeflow.transaction.TransactionType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

public final class RecurringDtos {

    private RecurringDtos() { }

    public record RecurringRequest(
            @NotBlank(message = "Informe a descrição.") @Size(max = 120, message = "A descrição deve ter no máximo 120 caracteres.") String description,
            @NotNull(message = "Informe o tipo.") TransactionType type,
            @NotNull(message = "Informe o valor.") @DecimalMin(value = "0.01", message = "O valor deve ser maior que zero.")
            @Digits(integer = 13, fraction = 2, message = "Use até 13 dígitos inteiros e 2 casas decimais.") BigDecimal amount,
            @NotNull(message = "Informe a conta.") UUID accountId, UUID categoryId, UUID paymentMethodId,
            @NotNull(message = "Informe a data inicial.") LocalDate startDate,
            @NotNull(message = "Informe a repetição.") @Valid RecurrenceRequest recurrence,
            @Size(max = 500, message = "As observações devem ter no máximo 500 caracteres.") String notes) { }

    public record RecurringResponse(UUID id, String description, TransactionType type, BigDecimal amount, UUID accountId, UUID categoryId,
                                    UUID paymentMethodId, boolean active, String notes, RecurrenceResponse recurrence, LocalDate nextOccurrence) { }

    public record SettleRecurringRequest(@NotNull(message = "Informe a ocorrência.") LocalDate occurrence, LocalDate settledDate) { }

    /** Ocorrência calculada de uma obrigação: {@code transactionId} só existe depois de liquidada. */
    public record Occurrence(UUID templateId, String description, TransactionType type, BigDecimal amount, UUID categoryId, LocalDate date,
                             boolean settled, UUID transactionId) { }
}
