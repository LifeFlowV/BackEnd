package br.com.lifeflow.eventplan.dto;

import br.com.lifeflow.event.EventStatus;
import br.com.lifeflow.transaction.TransactionStatus;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public final class EventPlanDtos {

    private EventPlanDtos() { }

    public record CostItemRequest(
            @NotBlank(message = "Informe a descrição.") @Size(max = 120, message = "A descrição deve ter no máximo 120 caracteres.") String description,
            UUID categoryId,
            @NotNull(message = "Informe o valor.") @DecimalMin(value = "0.01", message = "O valor deve ser maior que zero.")
            @Digits(integer = 13, fraction = 2, message = "Use até 13 dígitos inteiros e 2 casas decimais.") BigDecimal amount,
            @Size(max = 60, message = "O nome do grupo deve ter no máximo 60 caracteres.") String optionGroup) { }

    /** {@code amount} vazio usa a estimativa; {@code date} vazia usa hoje; {@code paid=false} cria uma conta a pagar. */
    public record ExpenseRequest(
            @NotNull(message = "Informe a conta.") UUID accountId,
            @DecimalMin(value = "0.01", message = "O valor deve ser maior que zero.")
            @Digits(integer = 13, fraction = 2, message = "Use até 13 dígitos inteiros e 2 casas decimais.") BigDecimal amount,
            LocalDate date,
            boolean paid) { }

    public record ReserveRequest(
            @NotNull(message = "Informe o valor.")
            @Digits(integer = 13, fraction = 2, message = "Use até 13 dígitos inteiros e 2 casas decimais.") BigDecimal amount,
            LocalDate date,
            @Size(max = 120, message = "A anotação deve ter no máximo 120 caracteres.") String note) { }

    /** Despesa vinculada: só aparece enquanto existir e não estiver cancelada nem estornada. */
    public record CostItemResponse(UUID id, String description, UUID categoryId, BigDecimal amount, String optionGroup, boolean selected,
                                   UUID transactionId, TransactionStatus transactionStatus, BigDecimal transactionAmount) { }

    public record ReserveResponse(UUID id, BigDecimal amount, LocalDate date, String note) { }

    public record PlanResponse(UUID eventId, String title, LocalDate date, EventStatus status, long daysUntil,
                               BigDecimal estimated, BigDecimal paid, BigDecimal reserved, BigDecimal outstanding, BigDecimal held,
                               BigDecimal toReserve, BigDecimal perWeek,
                               List<CostItemResponse> items, List<ReserveResponse> reserves) { }

    public record PlanSummary(UUID eventId, String title, LocalDate date, EventStatus status, long daysUntil,
                              BigDecimal estimated, BigDecimal paid, BigDecimal reserved, BigDecimal held, BigDecimal toReserve,
                              BigDecimal perWeek) { }

    /** {@code available} = saldo consolidado das contas menos o que está guardado para eventos. */
    public record PlansOverview(BigDecimal consolidatedBalance, BigDecimal totalHeld, BigDecimal available, BigDecimal totalToReserve,
                                List<PlanSummary> events) { }
}
