package br.com.lifeflow.card.domain;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Status derivado da fatura: aberta até o fechamento, fechada até o vencimento, vencida depois; paga se quitada. */
public enum InvoiceStatus {
    OPEN, CLOSED, PAID, OVERDUE;

    public static InvoiceStatus of(BigDecimal total, BigDecimal paid, LocalDate closingDate, LocalDate dueDate, LocalDate today) {
        if (total.signum() > 0 && paid.compareTo(total) >= 0) return PAID;
        if (!today.isAfter(closingDate)) return OPEN;
        if (!today.isAfter(dueDate)) return CLOSED;
        return OVERDUE;
    }
}
