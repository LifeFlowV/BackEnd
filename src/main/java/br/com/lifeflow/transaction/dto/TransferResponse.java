package br.com.lifeflow.transaction.dto;

import java.util.UUID;

public record TransferResponse(UUID groupId, TransactionResponse out, TransactionResponse in) { }
