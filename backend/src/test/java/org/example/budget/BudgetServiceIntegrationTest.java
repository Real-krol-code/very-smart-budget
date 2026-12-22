package org.example.budget;

import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import io.qameta.allure.Story;
import org.example.budget.api.CreateBudgetRequest;
import org.example.budget.api.UpdateBudgetRequest;
import org.example.budget.domain.Allocation;
import org.example.budget.domain.Budget;
import org.example.budget.domain.Share;
import org.example.budget.spending.SpendingService;
import org.example.common.api.ApiException;
import org.example.support.PostgresIntegrationTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;

import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("integration")
@Epic("Бюджетирование")
@Feature("Месячный бюджет")
class BudgetServiceIntegrationTest extends PostgresIntegrationTest {

    @Autowired
    private BudgetService budgetService;

    @Autowired
    private SpendingService spendingService;

    @Test
    @Story("Создание бюджета")
    @DisplayName("Бюджет сохраняется вместе с распределением по категориям")
    @Severity(SeverityLevel.BLOCKER)
    void createsBudgetWithAllocations() {
        UUID userId = insertUser(uniqueEmail());
        UUID first = insertExpenseCategory("Категория-" + UUID.randomUUID());
        UUID second = insertExpenseCategory("Категория-" + UUID.randomUUID());
        YearMonth month = currentMonth();
        CreateBudgetRequest request = new CreateBudgetRequest(
                month.toString(),
                100_000L,
                List.of(new Share(first, 5000), new Share(second, 5000))
        );

        Budget created = budgetService.create(
                userId,
                request,
                "key-" + UUID.randomUUID()
        );

        assertNotNull(created.id());
        assertEquals(month.toString(), created.month());
        assertEquals("RUB", created.currency());
        assertEquals(1L, created.version());
        assertEquals(100_000L, created.plannedIncomeMinor());
        assertEquals(2, created.allocations().size());
        assertEquals(
                100_000L,
                created.allocations().stream()
                        .mapToLong(Allocation::limitMinor)
                        .sum()
        );

        UUID budgetId = jdbc.queryForObject(
                "SELECT id FROM budgets WHERE user_id = ?",
                UUID.class,
                userId
        );
        assertEquals(budgetId, created.id());

        Budget stored = budgetService.get(userId, budgetId);

        assertEquals(created, stored);
        assertEquals(2, budgetService.categories(userId).stream()
                .filter(category -> category.id().equals(first) || category.id().equals(second))
                .count());
    }

    @Test
    @Story("Идемпотентность создания")
    @DisplayName("Повтор с тем же Idempotency-Key возвращает сохранённый ответ, другой запрос отклоняется")
    @Severity(SeverityLevel.BLOCKER)
    void replaysIdempotentCreateAndRejectsDifferentPayload() {
        UUID userId = insertUser(uniqueEmail());
        UUID category = insertExpenseCategory("Категория-" + UUID.randomUUID());
        YearMonth month = currentMonth();
        String key = "key-" + UUID.randomUUID();
        CreateBudgetRequest request = new CreateBudgetRequest(
                month.toString(),
                150_000L,
                List.of(new Share(category, 10000))
        );

        Budget first = budgetService.create(userId, request, key);
        Budget replay = budgetService.create(userId, request, key);

        // Сохранённый ответ читается из идемпотентного хранилища и обязан
        // совпадать с исходным бюджетом (включая распределение и версию).
        assertEquals(first, replay);
        assertEquals(1, jdbc.queryForObject(
                "SELECT COUNT(*) FROM budgets WHERE user_id = ?",
                Integer.class,
                userId
        ).intValue());

        ApiException conflict = assertThrows(
                ApiException.class,
                () -> budgetService.create(
                        userId,
                        new CreateBudgetRequest(
                                month.toString(),
                                150_001L,
                                List.of(new Share(category, 10000))
                        ),
                        key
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
        CreateBudgetRequest request = new CreateBudgetRequest(
                month.toString(),
                100_000L,
                List.of(new Share(category, 10000))
        );

        budgetService.create(userId, request, "key-" + UUID.randomUUID());

        ApiException duplicate = assertThrows(
                ApiException.class,
                () -> budgetService.create(userId, request, "key-" + UUID.randomUUID())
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
        CreateBudgetRequest create = new CreateBudgetRequest(
                month.toString(),
                100_000L,
                List.of(new Share(first, 5000), new Share(second, 5000))
        );
        budgetService.create(userId, create, "key-" + UUID.randomUUID());
        UUID budgetId = jdbc.queryForObject(
                "SELECT id FROM budgets WHERE user_id = ?",
                UUID.class,
                userId
        );

        Budget updated = budgetService.update(
                userId,
                budgetId,
                new UpdateBudgetRequest(1L, 200_000L, List.of(new Share(first, 10000)))
        );

        assertEquals(2L, updated.version());
        assertEquals(200_000L, updated.plannedIncomeMinor());
        assertEquals(1, updated.allocations().size());
        assertEquals(first, updated.allocations().getFirst().categoryId());

        ApiException stale = assertThrows(
                ApiException.class,
                () -> budgetService.update(
                        userId,
                        budgetId,
                        new UpdateBudgetRequest(1L, 300_000L, List.of(new Share(first, 10000)))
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
        CreateBudgetRequest create = new CreateBudgetRequest(
                previousMonth.toString(),
                100_000L,
                List.of(new Share(category, 10000))
        );
        budgetService.create(userId, create, "key-" + UUID.randomUUID());
        UUID budgetId = jdbc.queryForObject(
                "SELECT id FROM budgets WHERE user_id = ?",
                UUID.class,
                userId
        );

        ApiException locked = assertThrows(
                ApiException.class,
                () -> budgetService.update(
                        userId,
                        budgetId,
                        new UpdateBudgetRequest(1L, 200_000L, List.of(new Share(category, 10000)))
                )
        );

        assertEquals(HttpStatus.UNPROCESSABLE_CONTENT, locked.status());
        assertEquals("VALIDATION_FAILED", locked.code());
        assertEquals("BUDGET_MONTH_LOCKED", locked.details().getFirst().reason());
    }

    @Test
    @Story("Валидация запроса")
    @DisplayName("Пустой Idempotency-Key и недоступная категория отклоняются")
    @Severity(SeverityLevel.NORMAL)
    void rejectsInvalidKeyAndUnavailableCategory() {
        UUID userId = insertUser(uniqueEmail());
        YearMonth month = currentMonth();

        ApiException invalidKey = assertThrows(
                ApiException.class,
                () -> budgetService.create(
                        userId,
                        new CreateBudgetRequest(month.toString(), 100_000L, List.of()),
                        " "
                )
        );
        assertEquals(HttpStatus.BAD_REQUEST, invalidKey.status());
        assertEquals("INVALID_REQUEST", invalidKey.code());
        assertEquals("INVALID_IDEMPOTENCY_KEY", invalidKey.details().getFirst().reason());

        ApiException unavailable = assertThrows(
                ApiException.class,
                () -> budgetService.create(
                        userId,
                        new CreateBudgetRequest(
                                month.toString(),
                                100_000L,
                                List.of(new Share(UUID.randomUUID(), 10000))
                        ),
                        "key-" + UUID.randomUUID()
                )
        );
        assertEquals(HttpStatus.UNPROCESSABLE_CONTENT, unavailable.status());
        assertEquals("CATEGORY_UNAVAILABLE", unavailable.details().getFirst().reason());

        ApiException notFound = assertThrows(
                ApiException.class,
                () -> budgetService.get(userId, UUID.randomUUID())
        );
        assertEquals(HttpStatus.NOT_FOUND, notFound.status());
        assertEquals("NOT_FOUND", notFound.code());
    }

    @Test
    @Story("Валидация запроса")
    @DisplayName("Idempotency-Key длиннее 128 символов отклоняется")
    @Severity(SeverityLevel.NORMAL)
    void rejectsOverlongIdempotencyKey() {
        UUID userId = insertUser(uniqueEmail());
        UUID category = insertExpenseCategory("Категория-" + UUID.randomUUID());
        YearMonth month = currentMonth();

        ApiException exception = assertThrows(
                ApiException.class,
                () -> budgetService.create(
                        userId,
                        new CreateBudgetRequest(
                                month.toString(),
                                100_000L,
                                List.of(new Share(category, 10000))
                        ),
                        "x".repeat(129)
                )
        );

        assertEquals(HttpStatus.BAD_REQUEST, exception.status());
        assertEquals("INVALID_REQUEST", exception.code());
        assertEquals("INVALID_IDEMPOTENCY_KEY", exception.details().getFirst().reason());
    }

    @Test
    @Story("Чтение расходов")
    @DisplayName("Пустой набор категорий не выполняет SQL-выборку")
    @Severity(SeverityLevel.NORMAL)
    void returnsEmptySnapshotsForEmptyCategorySet() {
        UUID userId = insertUser(uniqueEmail());

        assertTrue(spendingService.read(userId, currentMonth(), Set.of()).isEmpty());
    }

    private static YearMonth currentMonth() {
        return YearMonth.now(ZoneOffset.UTC);
    }

    private static String uniqueEmail() {
        return "budget-" + UUID.randomUUID() + "@example.com";
    }
}
