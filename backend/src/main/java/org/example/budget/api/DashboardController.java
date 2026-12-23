package org.example.budget.api;

import org.example.auth.domain.Actor;
import org.example.budget.BudgetService;
import org.example.budget.domain.Budget;
import org.example.budget.spending.SpendingService.CategoryUsage;
import org.example.budget.spending.SpendingService;
import org.example.common.api.ApiException;
import org.example.transaction.api.TransactionDtos.Operation;
import org.example.transaction.TransactionQueryService;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;

@RestController
public class DashboardController {
    public record Dashboard(String month, String currency, Budget budget, long totalSpentMinor,
                            long uncategorizedSpentMinor, List<CategoryUsage> categories,
                            List<Operation> topExpenses) {}

    private final BudgetService budgets;
    private final SpendingService spending;
    private final TransactionQueryService transactions;

    public DashboardController(BudgetService budgets, SpendingService spending,
                               TransactionQueryService transactions) {
        this.budgets = budgets;
        this.spending = spending;
        this.transactions = transactions;
    }

    @GetMapping("/v1/dashboard")
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Dashboard dashboard(@AuthenticationPrincipal Actor actor,
                               @RequestParam(required = false) String month) {
        if (month != null && (!month.matches("[0-9]{4}-(0[1-9]|1[0-2])") || month.startsWith("0000"))) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", "Нужен месяц в формате ГГГГ-ММ");
        }
        YearMonth period = month == null ? spending.currentMonth() : YearMonth.parse(month);
        UUID user = actor.userId();
        Budget budget = budgets.forMonth(user, period);
        BigDecimal uncategorized = spending.uncategorized(user, period);
        var values = spending.read(user, period, null).values();
        BigDecimal total = values.stream().map(value -> value.usage().spentAmount())
                .reduce(uncategorized, BigDecimal::add);
        return new Dashboard(period.toString(), "RUB", budget,
                SpendingService.minor(total), SpendingService.minor(uncategorized),
                values.stream().map(SpendingService.Snapshot::view).toList(),
                transactions.topExpenses(user, period));
    }
}
