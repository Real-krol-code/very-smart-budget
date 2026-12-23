package org.example.budget;

import org.example.budget.api.CreateBudgetRequest;
import org.example.budget.api.UpdateBudgetRequest;
import org.example.budget.domain.Allocation;
import org.example.budget.domain.Budget;
import org.example.budget.domain.BudgetCalculator;
import org.example.budget.domain.Category;
import org.example.budget.spending.SpendingService;
import org.example.common.api.ApiException;
import org.example.common.application.IdempotencyService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.YearMonth;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Service
public class BudgetService {
    private static final long INITIAL_VERSION = 1;
    private static final int MAX_KEY_LENGTH = 128;
    private static final String CURRENCY = "RUB";

    private final BudgetRepository budgets;
    private final CategoryRepository categories;
    private final IdempotencyService idempotency;
    private final SpendingService spending;

    public BudgetService(BudgetRepository budgets, CategoryRepository categories,
                         IdempotencyService idempotency, SpendingService spending) {
        this.budgets = budgets;
        this.categories = categories;
        this.idempotency = idempotency;
        this.spending = spending;
    }

    public List<Category> categories(UUID user) {
        return categories.expenseCategories(user);
    }

    @Transactional
    public Budget create(UUID user, CreateBudgetRequest request, String key) {
        if (key == null || key.isBlank() || key.length() > MAX_KEY_LENGTH) {
            throw ApiException.invalid("Idempotency-Key", "INVALID_IDEMPOTENCY_KEY",
                    "Нужен Idempotency-Key длиной от 1 до " + MAX_KEY_LENGTH + " символов");
        }
        return idempotency.create(user, "CREATE_BUDGET", "budgets", key, request,
                Budget.class, () -> createBudget(user, request));
    }

    private Budget createBudget(UUID user, CreateBudgetRequest request) {
        YearMonth month = YearMonth.parse(request.month());
        var allocations = BudgetCalculator.calculate(request.plannedIncomeMinor(), request.allocations());
        var affected = lockCategories(user, month, allocations);
        var before = spending.read(user, month, affected);

        Budget budget = new Budget(UUID.randomUUID(), request.month(), INITIAL_VERSION,
                CURRENCY, request.plannedIncomeMinor(), allocations);
        if (!budgets.insert(user, budget)) {
            throw new ApiException(HttpStatus.CONFLICT, "BUDGET_ALREADY_EXISTS",
                    "Бюджет на этот месяц уже существует");
        }
        budgets.insertAllocations(budget.id(), allocations);
        spending.finish(user, month, before);
        return budget;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Budget get(UUID user, UUID id) {
        var header = header(user, id, false);
        return new Budget(id, YearMonth.from(header.start()).toString(), header.version(),
                header.currency(), header.income().movePointRight(2).longValueExact(),
                budgets.allocations(id));
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Budget forMonth(UUID user, YearMonth month) {
        return budgets.findId(user, month).map(id -> get(user, id)).orElse(null);
    }

    @Transactional
    public Budget update(UUID user, UUID id, UpdateBudgetRequest request) {
        var header = header(user, id, true);
        if (header.version() != request.version()) {
            throw versionConflict();
        }
        YearMonth month = YearMonth.from(header.start());
        if (!month.equals(spending.currentMonth())) {
            throw ApiException.violation("month", "BUDGET_MONTH_LOCKED",
                    "Изменять можно только бюджет текущего месяца");
        }

        var next = BudgetCalculator.calculate(request.plannedIncomeMinor(), request.allocations());
        var affected = lockCategories(user, month, next);
        budgets.allocations(id).forEach(item -> affected.add(item.categoryId()));
        var before = spending.read(user, month, affected);

        long version = budgets.updateIncome(user, id, request.version(), request.plannedIncomeMinor())
                .orElseThrow(BudgetService::versionConflict);
        budgets.deleteAllocations(id);
        budgets.insertAllocations(id, next);
        spending.finish(user, month, before);
        return new Budget(id, month.toString(), version, header.currency(), request.plannedIncomeMinor(), next);
    }

    private Set<UUID> lockCategories(UUID user, YearMonth month, List<Allocation> allocations) {
        spending.lockMonth(user, month);
        Set<UUID> ids = new HashSet<>();
        allocations.forEach(item -> ids.add(item.categoryId()));
        if (!categories.lockAvailable(user, "EXPENSE", ids)) {
            throw ApiException.violation("allocations", "CATEGORY_UNAVAILABLE",
                    "Категория недоступна для распределения бюджета");
        }
        return ids;
    }

    private BudgetRepository.Header header(UUID user, UUID id, boolean lock) {
        return budgets.findHeader(user, id, lock).orElseThrow(() ->
                new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Бюджет не найден"));
    }

    private static ApiException versionConflict() {
        return new ApiException(HttpStatus.CONFLICT, "VERSION_CONFLICT",
                "Бюджет уже изменён. Обновите данные");
    }
}
