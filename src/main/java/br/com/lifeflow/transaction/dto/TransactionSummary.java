package br.com.lifeflow.transaction.dto;

import java.math.BigDecimal;

/** Totais do filtro atual. "Realizado" = liquidado; "previsto" = planejado. Transferências e estornos não entram. */
public record TransactionSummary(BigDecimal income, BigDecimal expense, BigDecimal result,
                                 BigDecimal plannedIncome, BigDecimal plannedExpense, long count) { }
