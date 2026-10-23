package br.com.lifeflow.card.dto;

import br.com.lifeflow.card.domain.InvoiceStatus;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** DTOs do módulo de cartões. */
public final class CardDtos {

    private CardDtos() { }

    public record CardRequest(
            @NotBlank(message = "Informe o nome do cartão.") @Size(max = 80, message = "O nome deve ter no máximo 80 caracteres.") String name,
            @Size(max = 80, message = "A instituição deve ter no máximo 80 caracteres.") String institution,
            @Size(max = 30, message = "A bandeira deve ter no máximo 30 caracteres.") String brand,
            @NotNull(message = "Informe o limite.") @DecimalMin(value = "0.01", message = "O limite deve ser maior que zero.")
            @Digits(integer = 13, fraction = 2, message = "Use até 13 dígitos inteiros e 2 casas decimais.") BigDecimal creditLimit,
            @NotNull(message = "Informe o dia de fechamento.") @Min(value = 1, message = "Dia entre 1 e 31.") @Max(value = 31, message = "Dia entre 1 e 31.") Integer closingDay,
            @NotNull(message = "Informe o dia de vencimento.") @Min(value = 1, message = "Dia entre 1 e 31.") @Max(value = 31, message = "Dia entre 1 e 31.") Integer dueDay,
            @NotNull(message = "Informe a conta de pagamento.") UUID paymentAccountId,
            @Size(max = 500, message = "As observações devem ter no máximo 500 caracteres.") String notes) { }

    public record InvoiceSummary(UUID id, UUID cardId, String cardName, LocalDate closingDate, LocalDate dueDate,
                                 BigDecimal total, BigDecimal paid, BigDecimal remaining, InvoiceStatus status) { }

    public record CardResponse(UUID id, String name, String institution, String brand, BigDecimal creditLimit, int closingDay,
                               int dueDay, UUID paymentAccountId, boolean active, String notes, BigDecimal committedLimit,
                               BigDecimal availableLimit, InvoiceSummary currentInvoice, BigDecimal openInvoicesTotal) { }

    public record InvoiceLine(UUID installmentId, UUID purchaseId, String description, int number, int count, BigDecimal amount,
                              LocalDate purchaseDate, boolean paid) { }

    public record InvoicePaymentLine(UUID id, UUID accountId, BigDecimal amount, LocalDate paidDate) { }

    public record InvoiceDetail(InvoiceSummary summary, List<InvoiceLine> lines, List<InvoicePaymentLine> payments) { }

    public record PayInvoiceRequest(
            UUID accountId,
            @NotNull(message = "Informe o valor.") @DecimalMin(value = "0.01", message = "O valor deve ser maior que zero.")
            @Digits(integer = 13, fraction = 2, message = "Use até 13 dígitos inteiros e 2 casas decimais.") BigDecimal amount,
            LocalDate paidDate) { }

    public record PurchaseRequest(
            @NotNull(message = "Informe o cartão.") UUID cardId,
            @NotBlank(message = "Informe a descrição.") @Size(max = 120, message = "A descrição deve ter no máximo 120 caracteres.") String description,
            @NotNull(message = "Informe o valor total.") @DecimalMin(value = "0.01", message = "O valor deve ser maior que zero.")
            @Digits(integer = 13, fraction = 2, message = "Use até 13 dígitos inteiros e 2 casas decimais.") BigDecimal totalAmount,
            @NotNull(message = "Informe o número de parcelas.") @Min(value = 1, message = "Mínimo de 1 parcela.") @Max(value = 120, message = "Máximo de 120 parcelas.") Integer installments,
            @NotNull(message = "Informe a data da compra.") LocalDate purchaseDate,
            UUID categoryId,
            @Size(max = 500, message = "As observações devem ter no máximo 500 caracteres.") String notes) { }

    public record PurchaseUpdateRequest(
            @NotBlank(message = "Informe a descrição.") @Size(max = 120, message = "A descrição deve ter no máximo 120 caracteres.") String description,
            UUID categoryId,
            @Size(max = 500, message = "As observações devem ter no máximo 500 caracteres.") String notes) { }

    public record InstallmentLine(int number, BigDecimal amount, UUID invoiceId, LocalDate closingDate, LocalDate dueDate, LocalDate paidDate) { }

    public record PurchaseResponse(UUID id, UUID cardId, String description, BigDecimal totalAmount, int installmentsCount,
                                   LocalDate purchaseDate, UUID categoryId, String notes, List<InstallmentLine> installments,
                                   BigDecimal paidTotal, BigDecimal remainingTotal, int paidCount, int remainingCount) { }
}
