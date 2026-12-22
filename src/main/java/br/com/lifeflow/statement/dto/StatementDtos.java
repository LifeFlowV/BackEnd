package br.com.lifeflow.statement.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Importação de extrato. O arquivo (OFX ou CSV) é lido no aparelho; o servidor recebe só as linhas, confere o que já
 * existe e grava o que a pessoa confirmou. Valor positivo é entrada, negativo é saída.
 */
public final class StatementDtos {

    public static final int MAX_LINES = 1000;

    private StatementDtos() { }

    public record Line(
            @NotBlank(message = "Linha sem identificação.") @Size(max = 120, message = "Identificação da linha longa demais.") String ref,
            @NotNull(message = "Linha sem data.") LocalDate date,
            @NotNull(message = "Linha sem valor.") @Digits(integer = 13, fraction = 2, message = "Valor inválido.") BigDecimal amount,
            @NotBlank(message = "Linha sem descrição.") @Size(max = 500, message = "Descrição longa demais.") String description) { }

    public record PreviewRequest(
            @NotNull(message = "Informe a conta.") UUID accountId,
            @NotEmpty(message = "O arquivo não tem lançamentos.")
            @Size(max = MAX_LINES, message = "Importe no máximo 1000 lançamentos por vez.") List<@Valid @NotNull Line> lines) { }

    /**
     * NEW: não existe no app. IMPORTED: esta linha já foi importada. REGISTERED: já há um lançamento igual.
     * PLANNED / RECURRING: há uma conta prevista igual, que pode ser dada como paga. INVOICE / DEBT: parece o pagamento
     * de uma fatura ou parcela, que se registra na própria tela. BEFORE_OPENING / FUTURE: não pode ser importada.
     */
    public enum LineStatus { NEW, IMPORTED, REGISTERED, PLANNED, RECURRING, INVOICE, DEBT, BEFORE_OPENING, FUTURE }

    public record LinePreview(String ref, LineStatus status, UUID matchId, String matchDescription, LocalDate matchDate,
                              UUID suggestedCategoryId) { }

    public record Preview(LocalDate openingDate, List<LinePreview> lines) { }

    public enum Action { CREATE, SETTLE_PLANNED, SETTLE_RECURRING }

    public record Entry(
            @NotNull @Valid Line line,
            @NotNull(message = "Informe o que fazer com a linha.") Action action,
            UUID categoryId,
            UUID matchId,
            LocalDate matchDate) { }

    public record ImportRequest(
            @NotNull(message = "Informe a conta.") UUID accountId,
            @NotEmpty(message = "Escolha ao menos um lançamento.")
            @Size(max = MAX_LINES, message = "Importe no máximo 1000 lançamentos por vez.") List<@Valid @NotNull Entry> entries) { }

    public record ImportResult(UUID importId, int created, int settled, int skipped) { }

    public record ChangedLine(String description, BigDecimal amount, LocalDate date) { }

    /**
     * Uma importação que ainda pode ser desfeita: {@code toRemove} lançamentos criados por ela seriam estornados,
     * {@code toReopen} contas voltariam a previstas e {@code changed} foram alterados depois e ficariam como estão.
     */
    public record ImportSummary(UUID id, UUID accountId, String accountName, Instant createdAt, int created, int settled,
                                int toRemove, int toReopen, List<ChangedLine> changed) { }

    /** {@code removed}: lançamentos criados pela importação e estornados (o nome foi mantido por compatibilidade). */
    public record UndoResult(int removed, int reopened, int kept) { }
}
