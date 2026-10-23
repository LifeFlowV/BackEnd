package br.com.lifeflow.report;

import br.com.lifeflow.report.ReportService.Filters;
import br.com.lifeflow.report.dto.ReportDtos.*;
import br.com.lifeflow.security.AuthUser;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
public class ReportController {

    private static final String ISO = "yyyy-MM-dd";
    private final ReportService reports;
    private final DashboardService dashboard;

    public ReportController(ReportService reports, DashboardService dashboard) {
        this.reports = reports;
        this.dashboard = dashboard;
    }

    @GetMapping("/dashboard")
    public Dashboard dashboard(@AuthenticationPrincipal AuthUser user, @RequestParam(required = false) String month) {
        return dashboard.build(user.getId(), month == null || month.isBlank() ? YearMonth.now() : YearMonth.parse(month));
    }

    @GetMapping("/reports/financial")
    public FinancialReport financial(@AuthenticationPrincipal AuthUser user, @RequestParam @DateTimeFormat(pattern = ISO) LocalDate from,
            @RequestParam @DateTimeFormat(pattern = ISO) LocalDate to, @RequestParam(required = false) UUID categoryId,
            @RequestParam(required = false) UUID accountId, @RequestParam(required = false) UUID paymentMethodId) {
        return reports.financial(user.getId(), from, to, new Filters(categoryId, accountId, paymentMethodId));
    }

    @GetMapping("/reports/balance-history")
    public List<MonthValue> balanceHistory(@AuthenticationPrincipal AuthUser user, @RequestParam(defaultValue = "12") int months) {
        return reports.balanceHistory(user.getId(), Math.min(Math.max(months, 1), 60));
    }

    @GetMapping("/reports/obligations")
    public ObligationsReport obligations(@AuthenticationPrincipal AuthUser user, @RequestParam(defaultValue = "12") int months) {
        return reports.obligations(user.getId(), Math.min(Math.max(months, 1), 24));
    }

    @GetMapping("/reports/productivity")
    public ProductivityReport productivity(@AuthenticationPrincipal AuthUser user, @RequestParam @DateTimeFormat(pattern = ISO) LocalDate from,
            @RequestParam @DateTimeFormat(pattern = ISO) LocalDate to) {
        return reports.productivity(user.getId(), from, to);
    }
}
