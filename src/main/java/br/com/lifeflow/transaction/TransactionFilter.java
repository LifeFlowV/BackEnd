package br.com.lifeflow.transaction;

import java.time.LocalDate;
import java.util.UUID;

public record TransactionFilter(LocalDate from, LocalDate to, UUID categoryId, UUID accountId, UUID paymentMethodId,
                                TransactionStatus status, TransactionType type, UUID tagId, String q) { }
