package br.com.lifeflow.transaction;

/**
 * Critérios únicos de "o que conta como receita/despesa" (ADR-003). Usados por listagem, dashboard e relatórios,
 * para que todos os totais batam. Transferências, estornos (original e contrapartida) e pagamentos de fatura
 * (a despesa já foi reconhecida nas parcelas do cartão) ficam de fora.
 */
public final class TransactionRules {

    private TransactionRules() { }

    private static boolean neutral(FinancialTransaction t) {
        return t.getType().isTransfer() || t.isReversed() || t.getReversalOfId() != null || t.getSourceType() == SourceType.INVOICE_PAYMENT;
    }

    public static boolean isIncome(FinancialTransaction t) {
        return t.getType() == TransactionType.INCOME && !neutral(t);
    }

    public static boolean isExpense(FinancialTransaction t) {
        return t.getType() == TransactionType.EXPENSE && !neutral(t);
    }

    public static boolean isSettled(FinancialTransaction t) {
        return t.getStatus() == TransactionStatus.SETTLED;
    }

    public static boolean isPlanned(FinancialTransaction t) {
        return t.getStatus() == TransactionStatus.PLANNED;
    }

    /** Editável somente se manual e ainda "viva". */
    public static boolean isEditable(FinancialTransaction t) {
        return t.getSourceType() == null && t.getTransferGroupId() == null && t.getReversalOfId() == null
                && !t.isReversed() && t.getStatus() != TransactionStatus.CANCELED;
    }
}
