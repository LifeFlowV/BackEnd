package br.com.lifeflow.report;

import br.com.lifeflow.account.Account;
import br.com.lifeflow.account.AccountBalanceService;
import br.com.lifeflow.account.AccountRepository;
import br.com.lifeflow.calendar.CalendarService;
import br.com.lifeflow.calendar.dto.CalendarItem;
import br.com.lifeflow.card.CardService;
import br.com.lifeflow.card.domain.InvoiceStatus;
import br.com.lifeflow.debt.DebtService;
import br.com.lifeflow.report.ReportService.Entry;
import br.com.lifeflow.report.ReportService.Filters;
import br.com.lifeflow.report.dto.ReportDtos.*;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Indicadores da tela inicial, calculados com os dados reais do usuário (nada estático). */
@Service
public class DashboardService {

    private final ReportService reports;
    private final CalendarService calendar;
    private final AccountRepository accounts;
    private final AccountBalanceService balances;
    private final DebtService debts;
    private final CardService cards;
    private final Clock clock;

    public DashboardService(ReportService reports, CalendarService calendar, AccountRepository accounts, AccountBalanceService balances,
                            DebtService debts, CardService cards, Clock clock) {
        this.reports = reports;
        this.calendar = calendar;
        this.accounts = accounts;
        this.balances = balances;
        this.debts = debts;
        this.cards = cards;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Dashboard build(UUID userId, YearMonth month) {
        LocalDate today = LocalDate.now(clock);
        YearMonth thisMonth = YearMonth.from(today);
        LocalDate monthStart = month.atDay(1), monthEnd = month.atEndOfMonth();

        BigDecimal consolidated = accounts.findByUserId(userId).stream().filter(a -> !a.isArchived()).map(balances::current).reduce(BigDecimal.ZERO, BigDecimal::add);

        List<Entry> ledger = reports.ledger(userId, monthStart, monthEnd, Filters.NONE);
        BigDecimal income = ReportService.sum(ledger, Entry::income), expense = ReportService.sum(ledger, e -> !e.income());

        // compromissos financeiros: contas, obrigações recorrentes, parcelas de dívida e faturas, todos vinculados aos registros reais
        LocalDate lookBack = today.minusDays(180);
        LocalDate horizon = thisMonth.plusMonths(6).atEndOfMonth();
        LocalDate fetchEnd = horizon.isAfter(monthEnd) ? horizon : monthEnd;
        List<CalendarItem> financial = calendar.items(userId, lookBack.isAfter(monthStart) ? monthStart : lookBack, fetchEnd, ReportService.FINANCIAL_TYPES, null, null);

        List<CalendarItem> openOut = financial.stream().filter(i -> !i.done() && "OUT".equals(i.direction())).toList();
        List<CalendarItem> dueInMonth = openOut.stream().filter(i -> YearMonth.from(i.date()).equals(month)).toList();
        List<CalendarItem> overdue = openOut.stream().filter(CalendarItem::overdue).toList();
        BigDecimal billsToPay = total(dueInMonth), overdueAmount = total(overdue);

        BigDecimal openInvoices = cards.listInvoices(userId, null, null, null).stream().filter(i -> i.status() != InvoiceStatus.PAID)
                .map(i -> i.remaining()).reduce(BigDecimal.ZERO, BigDecimal::add);

        List<MonthValue> forecast = new ArrayList<>();
        for (int k = 1; k <= 6; k++) {
            YearMonth m = thisMonth.plusMonths(k);
            forecast.add(new MonthValue(m.toString(), total(openOut.stream().filter(i -> YearMonth.from(i.date()).equals(m)).toList())));
        }
        BigDecimal forecastThisMonth = total(openOut.stream().filter(i -> YearMonth.from(i.date()).equals(thisMonth)).toList());

        // produtividade
        List<CalendarItem> todayItems = calendar.items(userId, today, today, Set.of("TASK"), null, null);
        int doneToday = (int) todayItems.stream().filter(CalendarItem::done).count();
        int pendingToday = (int) todayItems.stream().filter(i -> !i.done() && !"CANCELED".equals(i.status())).count();
        int overdueTasks = (int) calendar.items(userId, today.minusDays(90), today.minusDays(1), Set.of("TASK"), null, null).stream().filter(i -> i.overdue() && !i.done()).count();

        LocalDate weekAhead = today.plusDays(7);
        List<CalendarItem> agenda = calendar.items(userId, today, weekAhead, null, null, null);
        List<UpcomingEvent> upcomingEvents = agenda.stream().filter(i -> i.type().equals("EVENT") && !i.done() && !"CANCELED".equals(i.status())).limit(8)
                .map(i -> new UpcomingEvent(i.title(), i.date(), i.startTime() == null ? null : i.startTime().toString(), i.endTime() == null ? null : i.endTime().toString(), i.allDay(), i.conflict())).toList();
        List<Commitment> commitments = agenda.stream().filter(i -> ReportService.FINANCIAL_TYPES.contains(i.type()) && !i.done()).limit(8)
                .map(i -> new Commitment(i.type(), i.title(), i.date(), i.amount(), i.direction(), i.overdue())).toList();

        // gráficos
        YearMonth first = month.minusMonths(5);
        List<Entry> sixMonths = reports.ledger(userId, first.atDay(1), monthEnd, Filters.NONE);

        return new Dashboard(month.toString(), consolidated, income, expense, income.subtract(expense), billsToPay, dueInMonth.size(), overdueAmount, overdue.size(),
                openInvoices, debts.remainingAt(userId, today), forecastThisMonth, forecast, todayItems.size(), doneToday, pendingToday, overdueTasks,
                upcomingEvents, commitments, reports.monthly(sixMonths, first, month), reports.byCategory(userId, ledger), reports.balanceHistory(userId, 6),
                reports.debtHistory(userId, 6), reports.byMethod(ledger));
    }

    private static BigDecimal total(List<CalendarItem> items) {
        return items.stream().map(i -> i.amount() == null ? BigDecimal.ZERO : i.amount()).reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
