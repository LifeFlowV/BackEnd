package br.com.lifeflow.transaction;

/** Origem de uma transação gerada pelo sistema. Transações manuais têm origem nula e são as únicas editáveis. */
public enum SourceType { DEBT_PAYMENT, INVOICE_PAYMENT, RECURRING }
