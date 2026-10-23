package br.com.lifeflow.debt.dto;

import br.com.lifeflow.debt.domain.InstallmentStatus;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** DTOs do módulo de dívidas. */
public final class DebtDtos {

    private DebtDtos() { }

    public enum DebtStatus { ACTIVE, OVERDUE, PAID }

    public record DebtRequest(
            @NotBlank(message = "Informe o nome da dívida.") @Size(max = 120, message = "O nome deve ter no máximo 120 caracteres.") String name,
            @NotBlank(message = "Informe o credor.") @Size(max = 120, message = "O credor deve ter no máximo 120 caracteres.") String creditor,
            UUID categoryId,
            @Size(max = 255, message = "A descrição deve ter no máximo 255 caracteres.") String description,
            @NotNull(message = "Informe o valor original.") @DecimalMin(value = "0.01", message = "O valor deve ser maior que zero.")
            @Digits(integer = 13, fraction = 2, message = "Use até 13 dígitos inteiros e 2 casas decimais.") BigDecimal originalAmount,
            @NotNull(message = "Informe a data de contratação.") LocalDate contractDate,
            @NotNull(message = "Informe o primeiro vencimento.") LocalDate firstDueDate,
            @NotNull(message = "Informe o número de parcelas.") @Min(value = 1, message = "Mínimo de 1 parcela.") @Max(value = 480, message = "Máximo de 480 parcelas.") Integer installments,
            @DecimalMin(value = "0", message = "A taxa não pode ser negativa.") @Digits(integer = 4, fraction = 4, message = "Taxa inválida.") BigDecimal interestRate,
            @DecimalMin(value = "0", message = "A multa não pode ser negativa.") @Digits(integer = 4, fraction = 4, message = "Multa inválida.") BigDecimal penaltyRate,
            UUID paymentMethodId,
            @Size(max = 500, message = "As observações devem ter no máximo 500 caracteres.") String notes) { }

    /** Só dados descritivos mudam; valores e cronograma são imutáveis (para alterar, recrie a dívida). */
    public record DebtUpdateRequest(
            @NotBlank(message = "Informe o nome da dívida.") @Size(max = 120, message = "O nome deve ter no máximo 120 caracteres.") String name,
            @NotBlank(message = "Informe o credor.") @Size(max = 120, message = "O credor deve ter no máximo 120 caracteres.") String creditor,
            UUID categoryId,
            @Size(max = 255, message = "A descrição deve ter no máximo 255 caracteres.") String description,
            @DecimalMin(value = "0", message = "A multa não pode ser negativa.") @Digits(integer = 4, fraction = 4, message = "Multa inválida.") BigDecimal penaltyRate,
            UUID paymentMethodId,
            @Size(max = 500, message = "As observações devem ter no máximo 500 caracteres.") String notes) { }

    public record InstallmentResponse(UUID id, int number, BigDecimal principal, BigDecimal interest, BigDecimal adjustment,
                                      BigDecimal totalDue, BigDecimal paid, BigDecimal remaining, LocalDate dueDate,
                                      InstallmentStatus status, LocalDate lastPaymentDate, BigDecimal suggestedPenalty) { }

    public record DebtResponse(UUID id, String name, String creditor, UUID categoryId, String description, BigDecimal originalAmount,
                               LocalDate contractDate, LocalDate firstDueDate, int installmentsCount, BigDecimal interestRate,
                               BigDecimal penaltyRate, UUID paymentMethodId, String notes, BigDecimal totalDue, BigDecimal totalPaid,
                               BigDecimal remaining, int paidInstallments, int remainingInstallments, DebtStatus status,
                               LocalDate nextDueDate, List<InstallmentResponse> installments) { }

    public record PayInstallmentRequest(
            @NotNull(message = "Informe a conta.") UUID accountId,
            @NotNull(message = "Informe o valor.") @DecimalMin(value = "0.01", message = "O valor deve ser maior que zero.")
            @Digits(integer = 13, fraction = 2, message = "Use até 13 dígitos inteiros e 2 casas decimais.") BigDecimal amount,
            LocalDate paidDate,
            @DecimalMin(value = "0", message = "Não pode ser negativo.") @Digits(integer = 13, fraction = 2, message = "Valor inválido.") BigDecimal lateFee,
            @DecimalMin(value = "0", message = "Não pode ser negativo.") @Digits(integer = 13, fraction = 2, message = "Valor inválido.") BigDecimal discount,
            @Size(max = 255, message = "As observações devem ter no máximo 255 caracteres.") String notes) { }

    public record InstallmentView(UUID id, UUID debtId, String debtName, String creditor, int number, int count, LocalDate dueDate,
                                  BigDecimal totalDue, BigDecimal paid, BigDecimal remaining, InstallmentStatus status) { }

    public record MonthForecast(String month, BigDecimal planned, BigDecimal paid) { }

    public record DebtSummary(BigDecimal totalOriginal, BigDecimal totalDue, BigDecimal totalPaid, BigDecimal totalRemaining,
                              int activeDebts, int remainingInstallments, int overdueInstallments, BigDecimal overdueAmount,
                              List<InstallmentView> upcoming, List<MonthForecast> forecast) { }
}
