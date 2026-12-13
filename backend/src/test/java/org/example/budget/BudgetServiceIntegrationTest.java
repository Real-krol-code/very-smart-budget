package org.example.budget;

import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import io.qameta.allure.Story;
import org.example.budget.BudgetDtos.Allocation;
import org.example.budget.BudgetDtos.Budget;
import org.example.budget.BudgetDtos.Create;
import org.example.budget.BudgetDtos.Problem;
import org.example.budget.BudgetDtos.Share;
import org.example.budget.BudgetDtos.Update;
import org.example.common.api.ApiException;
import org.example.common.application.CommandResult;
import org.example.support.PostgresIntegrationTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

@Tag("integration")
@Epic("Бюджетирование")
@Feature("Месячный бюджет")
class BudgetServiceIntegrationTest extends PostgresIntegrationTest {

    @Autowired
    private BudgetService budgetService;

    @Test
    @Story("Создание бюджета")
    @DisplayName("Бюджет сохраняется вместе с распределением по категориям")
    @Severity(SeverityLevel.BLOCKER)
    void createsBudgetWithAllocations() {
        UUID userId = insertUser(uniqueEmail());
        UUID first = insertExpenseCategory("Категория-" + UUID.randomUUID());
        UUID second = insertExpenseCategory("Категория-" + UUID.randomUUID());
        YearMonth month = currentMonth();
        Create request = new Create(
                month.toString(),
                100_000,
                List.of(new Share(first, 5000), new Share(second, 5000))
        );

        CommandResult created = budgetService.create(
                userId,
                request,
                "key-" + UUID.randomUUID(),
                budgetJson(month, 100_000)
        );

        assertEquals(201, created.status());
        assertNotNull(created.body());

        UUID budgetId = jdbc.queryForObject(
                "SELECT id FROM budgets WHERE user_id = ?",
                UUID.class,
                userId
        );
        Budget budget = budgetService.get(userId, budgetId);

        assertEquals(month.toString(), budget.month());
        assertEquals(1, budget.version());
        assertEquals(100_000, budget.plannedIncomeMinor());
        assertEquals(2, budget.allocations().size());
        assertEquals(
                100_000L,
                budget.allocations().stream()
                        .mapToLong(Allocation::limitMinor)
                        .sum()
        );
        assertEquals(2, budgetService.categories(userId).stream()
                .filter(category -> category.id().equals(first) || category.id().equals(second))
                .count());
    }

    @Test
    @Story("Идемпотентность создания")
    @DisplayName("Повтор с тем же Idempotency-Key возвращает сохранённый ответ, другой запрос отклоняется")
    @Severity(SeverityLevel.BLOCKER)
    void replaysIdempotentCreateAndRejectsDifferentPayload() throws Exception {
        UUID userId = insertUser(uniqueEmail());
        UUID category = insertExpenseCategory("Категория-" + UUID.randomUUID());
        YearMonth month = currentMonth();
        String key = "key-" + UUID.randomUUID();
        Create request = new Create(
                month.toString(),
                150_000,
                List.of(new Share(category, 10000))
        );

        CommandResult first = budgetService.create(
                userId,
                request,
                key,
                budgetJson(month, 150_000)
        );
        CommandResult replay = budgetService.create(
                userId,
                request,
                key,
                budgetJson(month, 150_000)
        );

        // PostgreSQL хранит response_body в JSONB и нормализует порядок ключей,
        // поэтому сравниваем ответы семантически, а не как строки.
        var json = tools.jackson.databind.json.JsonMapper.builder().build();
        assertEquals(201, replay.status());
        assertEquals(json.readTree(first.body()), json.readTree(replay.body()));
        assertEquals(1, jdbc.queryForObject(
                "SELECT COUNT(*) FROM budgets WHERE user_id = ?",
                Integer.class,
                userId
        ).intValue());

        ApiException conflict = assertThrows(
                ApiException.class,
                () -> budgetService.create(
                        userId,
                        request,
                        key,
                        budgetJson(month, 999_999)
                )
        );
        assertEquals(HttpStatus.CONFLICT, conflict.status());
        assertEquals("IDEMPOTENCY_CONFLICT", conflict.code());
    }

    @Test
    @Story("Создание бюджета")
    @DisplayName("Нельзя создать второй бюджет на тот же месяц")
    @Severity(SeverityLevel.CRITICAL)
    void rejectsDuplicateBudgetForSameMonth() {
        UUID userId = insertUser(uniqueEmail());
        UUID category = insertExpenseCategory("Категория-" + UUID.randomUUID());
        YearMonth month = currentMonth();
        Create request = new Create(
                month.toString(),
                100_000,
                List.of(new Share(category, 10000))
        );

        budgetService.create(userId, request, "key-" + UUID.randomUUID(), budgetJson(month, 100_000));

        ApiException duplicate = assertThrows(
                ApiException.class,
                () -> budgetService.create(
                        userId,
                        request,
                        "key-" + UUID.randomUUID(),
                        budgetJson(month, 100_000)
                )
        );
        assertEquals(HttpStatus.CONFLICT, duplicate.status());
        assertEquals("BUDGET_ALREADY_EXISTS", duplicate.code());
    }

    @Test
    @Story("Изменение бюджета")
    @DisplayName("Изменение текущего месяца увеличивает версию и защищено от устаревшей версии")
    @Severity(SeverityLevel.CRITICAL)
    void updatesCurrentMonthBudgetWithVersionCheck() {
        UUID userId = insertUser(uniqueEmail());
        UUID first = insertExpenseCategory("Категория-" + UUID.randomUUID());
        UUID second = insertExpenseCategory("Категория-" + UUID.randomUUID());
        YearMonth month = currentMonth();
        Create create = new Create(
                month.toString(),
                100_000,
                List.of(new Share(first, 5000), new Share(second, 5000))
        );
        budgetService.create(userId, create, "key-" + UUID.randomUUID(), budgetJson(month, 100_000));
        UUID budgetId = jdbc.queryForObject(
                "SELECT id FROM budgets WHERE user_id = ?",
                UUID.class,
                userId
        );

        Budget updated = budgetService.update(
                userId,
                budgetId,
                new Update(1, 200_000, List.of(new Share(first, 10000)))
        );

        assertEquals(2, updated.version());
        assertEquals(200_000, updated.plannedIncomeMinor());
        assertEquals(1, updated.allocations().size());

        ApiException stale = assertThrows(
                ApiException.class,
                () -> budgetService.update(
                        userId,
                        budgetId,
                        new Update(1, 300_000, List.of(new Share(first, 10000)))
                )
        );
        assertEquals(HttpStatus.CONFLICT, stale.status());
        assertEquals("VERSION_CONFLICT", stale.code());
    }

    @Test
    @Story("Изменение бюджета")
    @DisplayName("Бюджет прошлого месяца изменить нельзя")
    @Severity(SeverityLevel.NORMAL)
    void rejectsUpdateForNonCurrentMonth() {
        UUID userId = insertUser(uniqueEmail());
        UUID category = insertExpenseCategory("Категория-" + UUID.randomUUID());
        YearMonth previousMonth = currentMonth().minusMonths(1);
        Create create = new Create(
                previousMonth.toString(),
                100_000,
                List.of(new Share(category, 10000))
        );
        budgetService.create(
                userId,
                create,
                "key-" + UUID.randomUUID(),
                budgetJson(previousMonth, 100_000)
        );
        UUID budgetId = jdbc.queryForObject(
                "SELECT id FROM budgets WHERE user_id = ?",
                UUID.class,
                userId
        );

        Problem locked = assertThrows(
                Problem.class,
                () -> budgetService.update(
                        userId,
                        budgetId,
                        new Update(1, 200_000, List.of(new Share(category, 10000)))
                )
        );

        assertEquals(422, locked.status);
        assertEquals("BUDGET_MONTH_LOCKED", locked.reason);
    }

    @Test
    @Story("Валидация запроса")
    @DisplayName("Пустой Idempotency-Key и недоступная категория отклоняются")
    @Severity(SeverityLevel.NORMAL)
    void rejectsInvalidKeyAndUnavailableCategory() {
        UUID userId = insertUser(uniqueEmail());
        YearMonth month = currentMonth();

        Problem invalidKey = assertThrows(
                Problem.class,
                () -> budgetService.create(
                        userId,
                        new Create(month.toString(), 100_000, List.of()),
                        " ",
                        budgetJson(month, 100_000)
                )
        );
        assertEquals(400, invalidKey.status);
        assertEquals("INVALID_IDEMPOTENCY_KEY", invalidKey.reason);

        Problem unavailable = assertThrows(
                Problem.class,
                () -> budgetService.create(
                        userId,
                        new Create(
                                month.toString(),
                                100_000,
                                List.of(new Share(UUID.randomUUID(), 10000))
                        ),
                        "key-" + UUID.randomUUID(),
                        budgetJson(month, 100_000)
                )
        );
        assertEquals(422, unavailable.status);
        assertEquals("CATEGORY_UNAVAILABLE", unavailable.reason);

        ApiException notFound = assertThrows(
                ApiException.class,
                () -> budgetService.get(userId, UUID.randomUUID())
        );
        assertEquals(HttpStatus.NOT_FOUND, notFound.status());
    }

    private static YearMonth currentMonth() {
        return YearMonth.now(ZoneOffset.UTC);
    }

    private static String budgetJson(YearMonth month, long incomeMinor) {
        return "{\"month\":\"" + month
                + "\",\"plannedIncomeMinor\":" + incomeMinor
                + ",\"allocations\":[]}";
    }

    private static String uniqueEmail() {
        return "budget-" + UUID.randomUUID() + "@example.com";
    }
}
