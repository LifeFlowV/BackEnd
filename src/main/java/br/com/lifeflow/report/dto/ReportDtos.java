package br.com.lifeflow.report.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public final class ReportDtos {

    private ReportDtos() { }

    public record MonthlyPoint(String month, BigDecimal income, BigDecimal expense, BigDecimal result) { }
    public record CategoryTotal(UUID categoryId, String name, UUID parentId, String parentName, BigDecimal amount) { }
    public record NamedTotal(String name, BigDecimal amount) { }
    public record MonthValue(String month, BigDecimal value) { }

    /** Despesas incluem as parcelas de cartão pelo mês de vencimento da fatura (competência); pagamentos de fatura não entram (ADR-017). */
    public record FinancialReport(LocalDate from, LocalDate to, BigDecimal totalIncome, BigDecimal totalExpense, List<MonthlyPoint> monthly,
                                  List<CategoryTotal> byCategory, List<NamedTotal> byPaymentMethod, List<NamedTotal> byCard) { }

    public record ObligationMonth(String month, BigDecimal debts, BigDecimal cards, BigDecimal recurring, BigDecimal other, BigDecimal total) { }

    public record ObligationsReport(List<ObligationMonth> future, List<MonthValue> paidByMonth, BigDecimal debtsRemaining, List<MonthValue> debtsRemainingHistory) { }

    public record ProductivityReport(LocalDate from, LocalDate to, int tasksDone, int tasksPending, int tasksOverdue, int tasksCanceled,
                                     double completionRate, double plannedHours, int eventsDone, int eventsNotDone, int eventsScheduled, int eventsCanceled) { }

    public record Commitment(String type, String title, LocalDate date, BigDecimal amount, String direction, boolean overdue) { }
    public record UpcomingEvent(String title, LocalDate date, String startTime, String endTime, boolean allDay, boolean conflict) { }

    public record Dashboard(String month, BigDecimal consolidatedBalance, BigDecimal monthIncome, BigDecimal monthExpense, BigDecimal monthResult,
                            BigDecimal billsToPay, int billsToPayCount, BigDecimal overdueAmount, int overdueCount, BigDecimal openInvoices,
                            BigDecimal debtsRemaining, BigDecimal forecastThisMonth, List<MonthValue> forecastNextMonths,
                            int tasksToday, int tasksDoneToday, int tasksPending, int tasksOverdue,
                            List<UpcomingEvent> upcomingEvents, List<Commitment> upcomingCommitments,
                            List<MonthlyPoint> incomeVsExpense, List<CategoryTotal> expenseByCategory, List<MonthValue> balanceEvolution,
                            List<MonthValue> debtEvolution, List<NamedTotal> byPaymentMethod) { }
}
