package br.com.lifeflow.transaction.dto;

import br.com.lifeflow.transaction.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Set;
import java.util.UUID;

public record TransactionResponse(UUID id, TransactionType type, String description, BigDecimal amount, LocalDate competenceDate,
                                  LocalDate dueDate, LocalDate settledDate, TransactionStatus status, UUID accountId, UUID categoryId,
                                  UUID paymentMethodId, String notes, UUID transferGroupId, UUID reversalOfId, boolean reversed,
                                  SourceType sourceType, Set<UUID> tagIds, boolean editable, boolean overdue) {

    public static TransactionResponse from(FinancialTransaction t, LocalDate today) {
        boolean overdue = t.getStatus() == TransactionStatus.PLANNED && t.getDueDate() != null && t.getDueDate().isBefore(today);
        return new TransactionResponse(t.getId(), t.getType(), t.getDescription(), t.getAmount(), t.getCompetenceDate(), t.getDueDate(),
                t.getSettledDate(), t.getStatus(), t.getAccountId(), t.getCategoryId(), t.getPaymentMethodId(), t.getNotes(),
                t.getTransferGroupId(), t.getReversalOfId(), t.isReversed(), t.getSourceType(), Set.copyOf(t.getTagIds()),
                TransactionRules.isEditable(t), overdue);
    }
}
