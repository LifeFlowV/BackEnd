package br.com.lifeflow.eventplan.dto;

import br.com.lifeflow.event.EventStatus;
import br.com.lifeflow.transaction.TransactionStatus;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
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

    /**
     * Item pago no cartão. Com {@code purchaseId}, vincula uma compra já lançada em Cartões; sem ele, lança a compra
     * em {@code cardId} ({@code amount} vazio usa a estimativa, {@code installments} vazio é à vista, {@code date} vazia é hoje).
     */
    public record CardPurchaseLinkRequest(
            UUID purchaseId,
            UUID cardId,
            @DecimalMin(value = "0.01", message = "O valor deve ser maior que zero.")
            @Digits(integer = 13, fraction = 2, message = "Use até 13 dígitos inteiros e 2 casas decimais.") BigDecimal amount,
            @Min(value = 1, message = "Mínimo de 1 parcela.") @Max(value = 120, message = "Máximo de 120 parcelas.") Integer installments,
            LocalDate date) { }

    public record ReserveRequest(
            @NotNull(message = "Informe o valor.")
            @Digits(integer = 13, fraction = 2, message = "Use até 13 dígitos inteiros e 2 casas decimais.") BigDecimal amount,
            LocalDate date,
            @Size(max = 120, message = "A anotação deve ter no máximo 120 caracteres.") String note) { }

    /**
     * Despesa vinculada: só aparece enquanto existir e não estiver cancelada nem estornada. {@code cardPaid} soma as
     * parcelas de faturas já quitadas.
     */
    public record CostItemResponse(UUID id, String description, UUID categoryId, BigDecimal amount, String optionGroup, boolean selected,
                                   UUID transactionId, TransactionStatus transactionStatus, BigDecimal transactionAmount,
                                   UUID cardPurchaseId, String cardName, Integer installments, BigDecimal cardTotal, BigDecimal cardPaid) { }

    public record ReserveResponse(UUID id, BigDecimal amount, LocalDate date, String note) { }

    /**
     * {@code occurrenceDate}: a repetição planejada (nulo em evento sem repetição). {@code offSeries}: a data saiu da
     * série, então a reserva está liberada. {@code copyFrom}: outra data de onde os custos podem ser copiados.
     */
    public record PlanResponse(UUID eventId, LocalDate occurrenceDate, boolean offSeries, LocalDate copyFrom,
                               String title, LocalDate date, EventStatus status, long daysUntil,
                               BigDecimal estimated, BigDecimal paid, BigDecimal reserved, BigDecimal outstanding, BigDecimal held,
                               BigDecimal toReserve, BigDecimal perWeek,
                               List<CostItemResponse> items, List<ReserveResponse> reserves) { }

    public record PlanSummary(UUID eventId, LocalDate occurrenceDate, boolean offSeries, String title, LocalDate date, EventStatus status, long daysUntil,
                              BigDecimal estimated, BigDecimal paid, BigDecimal reserved, BigDecimal held, BigDecimal toReserve,
                              BigDecimal perWeek) { }

    /**
     * @param available        saldo das contas menos o guardado para eventos ({@code totalHeld}) e para metas
     *                         ({@code goalsSaved}).
     * @param totalHeldInBills parte de {@code totalHeld} guardada para contas e faturas que já vencem até o fim deste mês
     *                         (ou estão atrasadas). Quem soma "guardado" com "a pagar" desconta isso para não contar duas vezes.
     */
    public record PlansOverview(BigDecimal consolidatedBalance, BigDecimal totalHeld, BigDecimal totalHeldInBills, BigDecimal goalsSaved,
                                BigDecimal available, BigDecimal totalToReserve, List<PlanSummary> events) { }
}
