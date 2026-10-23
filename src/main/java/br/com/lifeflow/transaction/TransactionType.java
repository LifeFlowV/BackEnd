package br.com.lifeflow.transaction;

public enum TransactionType {
    INCOME, EXPENSE, TRANSFER_IN, TRANSFER_OUT;

    public boolean isTransfer() { return this == TRANSFER_IN || this == TRANSFER_OUT; }
    /** Entradas no caixa da conta. */
    public boolean isCredit() { return this == INCOME || this == TRANSFER_IN; }
}
