package br.com.lifeflow.debt.domain;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Status derivado (nunca armazenado): atraso depende da data de hoje. */
public enum InstallmentStatus {
    OPEN, PARTIAL, PAID, OVERDUE;

    public static InstallmentStatus of(BigDecimal totalDue, BigDecimal paid, LocalDate dueDate, LocalDate today) {
        if (totalDue.signum() > 0 && paid.compareTo(totalDue) >= 0) return PAID;
        if (dueDate.isBefore(today)) return OVERDUE;
        return paid.signum() > 0 ? PARTIAL : OPEN;
    }
}
