package org.example.finance;

import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import io.qameta.allure.Story;
import org.example.finance.GoalDtos.ContributionRequest;
import org.example.finance.GoalDtos.CreateGoalRequest;
import org.example.finance.GoalDtos.GoalPage;
import org.example.finance.GoalDtos.GoalView;
import org.example.support.PostgresIntegrationTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("integration")
@Epic("Финансовые цели")
@Feature("Накопительные цели")
class GoalServiceIntegrationTest extends PostgresIntegrationTest {

    @Autowired
    private GoalService goalService;

    @Test
    @Story("Создание цели и пополнения")
    @DisplayName("Цель накапливает взносы и автоматически завершается при достижении суммы")
    @Severity(SeverityLevel.BLOCKER)
    void tracksGoalProgressUntilCompletion() {
        UUID userId = insertUser(uniqueEmail());
        GoalView created = goalService.create(
                userId,
                new CreateGoalRequest(
                        "Отпуск",
                        "Поездка летом",
                        new BigDecimal("1000.00"),
                        "RUB",
                        futureDate()
                )
        );

        assertEquals("ACTIVE", created.status());
        assertEquals(0, created.savedAmount().compareTo(BigDecimal.ZERO));
        assertEquals(0, created.progressPercent().compareTo(BigDecimal.ZERO));

        var first = goalService.contribute(
                userId,
                created.id(),
                "contribution-" + UUID.randomUUID(),
                new ContributionRequest(new BigDecimal("250.00"), "первый взнос")
        );
        assertFalse(first.replayed());
        assertEquals(0, first.response().goal().savedAmount().compareTo(new BigDecimal("250.00")));
        assertEquals(0, first.response().goal().progressPercent().compareTo(new BigDecimal("25.00")));
        assertEquals(0, first.response().goal().remainingAmount().compareTo(new BigDecimal("750.00")));

        var second = goalService.contribute(
                userId,
                created.id(),
                "contribution-" + UUID.randomUUID(),
                new ContributionRequest(new BigDecimal("750.00"), "финальный взнос")
        );
        assertEquals("COMPLETED", second.response().goal().status());
        assertTrue(second.response().goal().achieved());
        assertEquals(0, second.response().goal().remainingAmount().compareTo(BigDecimal.ZERO));
        assertEquals(0, second.response().goal().progressPercent().compareTo(new BigDecimal("100.00")));

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> goalService.contribute(
                        userId,
                        created.id(),
                        "contribution-" + UUID.randomUUID(),
                        new ContributionRequest(BigDecimal.ONE, "поздно")
                )
        );
        assertEquals(HttpStatus.CONFLICT, exception.getStatusCode());
    }

    @Test
    @Story("Список целей")
    @DisplayName("Список целей фильтруется по владельцу и статусу, поддерживает курсор")
    @Severity(SeverityLevel.CRITICAL)
    void listsOnlyOwnGoalsWithPagination() {
        UUID userId = insertUser(uniqueEmail());
        UUID otherUserId = insertUser(uniqueEmail());

        for (String name : new String[]{"Цель 1", "Цель 2", "Цель 3"}) {
            goalService.create(
                    userId,
                    new CreateGoalRequest(
                            name,
                            null,
                            new BigDecimal("500.00"),
                            "RUB",
                            futureDate()
                    )
            );
        }
        GoalView otherGoal = goalService.create(
                otherUserId,
                new CreateGoalRequest(
                        "Чужая цель",
                        null,
                        new BigDecimal("100.00"),
                        "RUB",
                        futureDate()
                )
        );

        GoalPage firstPage = goalService.list(userId, "ACTIVE", null, 2);
        assertEquals(2, firstPage.items().size());
        assertNotNull(firstPage.nextCursor());
        assertTrue(firstPage.items().stream()
                .noneMatch(goal -> goal.id().equals(otherGoal.id())));

        GoalPage secondPage =
                goalService.list(userId, "ACTIVE", firstPage.nextCursor(), 2);
        assertEquals(1, secondPage.items().size());
        assertEquals(null, secondPage.nextCursor());

        ResponseStatusException notFound = assertThrows(
                ResponseStatusException.class,
                () -> goalService.view(userId, otherGoal.id())
        );
        assertEquals(HttpStatus.NOT_FOUND, notFound.getStatusCode());
    }

    @Test
    @Story("Валидация цели")
    @DisplayName("Некорректные параметры цели отклоняются с перечнем ошибок")
    @Severity(SeverityLevel.NORMAL)
    void rejectsInvalidGoal() {
        UUID userId = insertUser(uniqueEmail());

        GoalService.ValidationException exception = assertThrows(
                GoalService.ValidationException.class,
                () -> goalService.create(
                        userId,
                        new CreateGoalRequest(
                                " ",
                                null,
                                BigDecimal.ZERO,
                                "rub",
                                LocalDate.now(ZoneOffset.UTC).minusDays(1)
                        )
                )
        );

        assertFalse(exception.errors.isEmpty());
        assertTrue(exception.errors.stream()
                .anyMatch(error -> "name".equals(error.field())));
        assertTrue(exception.errors.stream()
                .anyMatch(error -> "targetAmount".equals(error.field())));
        assertTrue(exception.errors.stream()
                .anyMatch(error -> "targetDate".equals(error.field())));
    }

    @Test
    @Story("Идемпотентность пополнения")
    @DisplayName("Повтор ключа возвращает сохранённый ответ, другой запрос отклоняется")
    @Severity(SeverityLevel.NORMAL)
    void replaysContributionAndRejectsDifferentPayload() {
        UUID userId = insertUser(uniqueEmail());
        GoalView goal = goalService.create(
                userId,
                new CreateGoalRequest(
                        "Цель", null, new BigDecimal("1000.00"), "RUB", futureDate()
                )
        );
        String key = "contribution-" + UUID.randomUUID();
        ContributionRequest request = new ContributionRequest(new BigDecimal("100.00"), null);

        var first = goalService.contribute(userId, goal.id(), key, request);
        var replay = goalService.contribute(userId, goal.id(), key, request);

        assertFalse(first.replayed());
        assertTrue(replay.replayed());
        assertEquals(
                first.response().contribution().id(),
                replay.response().contribution().id()
        );
        assertEquals(
                0,
                first.response().goal().savedAmount()
                        .compareTo(replay.response().goal().savedAmount())
        );

        ResponseStatusException conflict = assertThrows(
                ResponseStatusException.class,
                () -> goalService.contribute(
                        userId,
                        goal.id(),
                        key,
                        new ContributionRequest(new BigDecimal("200.00"), null)
                )
        );
        assertEquals(HttpStatus.CONFLICT, conflict.getStatusCode());
    }

    @Test
    @Story("Идемпотентность пополнения")
    @DisplayName("Повреждённое сохранённое тело ответа приводит к IllegalStateException")
    @Severity(SeverityLevel.NORMAL)
    void wrapsCorruptedIdempotencyPayload() {
        UUID userId = insertUser(uniqueEmail());
        GoalView goal = goalService.create(
                userId,
                new CreateGoalRequest(
                        "Цель", null, new BigDecimal("1000.00"), "RUB", futureDate()
                )
        );
        String key = "contribution-" + UUID.randomUUID();
        ContributionRequest request = new ContributionRequest(new BigDecimal("100.00"), null);
        goalService.contribute(userId, goal.id(), key, request);
        jdbc.update("""
                UPDATE idempotency_records SET response_body = '[]'::jsonb
                WHERE user_id = ? AND operation = 'goal.contribution'
                  AND resource_id = ? AND idempotency_key = ?
                """, userId, goal.id().toString(), key);

        assertThrows(
                IllegalStateException.class,
                () -> goalService.contribute(userId, goal.id(), key, request)
        );
    }

    @Test
    @Story("Валидация пополнения")
    @DisplayName("Пополнение сверх остатка отклоняется с HTTP 422")
    @Severity(SeverityLevel.NORMAL)
    void rejectsContributionExceedingRemaining() {
        UUID userId = insertUser(uniqueEmail());
        GoalView goal = goalService.create(
                userId,
                new CreateGoalRequest(
                        "Цель", null, new BigDecimal("100.00"), "RUB", futureDate()
                )
        );

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> goalService.contribute(
                        userId,
                        goal.id(),
                        "contribution-" + UUID.randomUUID(),
                        new ContributionRequest(new BigDecimal("100.01"), null)
                )
        );

        assertEquals(HttpStatus.UNPROCESSABLE_CONTENT, exception.getStatusCode());
    }

    @Test
    @Story("Список целей")
    @DisplayName("Список без фильтра статуса возвращает все цели пользователя")
    @Severity(SeverityLevel.NORMAL)
    void listsGoalsWithoutStatusFilter() {
        UUID userId = insertUser(uniqueEmail());
        goalService.create(
                userId,
                new CreateGoalRequest(
                        "Цель", null, new BigDecimal("500.00"), "RUB", futureDate()
                )
        );

        GoalPage page = goalService.list(userId, null, null, 50);

        assertEquals(1, page.items().size());
        assertNull(page.nextCursor());
    }

    @Test
    @Story("Список целей")
    @DisplayName("Некорректный курсор и некорректная Base64-строка отклоняются с HTTP 400")
    @Severity(SeverityLevel.NORMAL)
    void rejectsMalformedCursors() {
        UUID userId = insertUser(uniqueEmail());
        String noSeparator = Base64.getUrlEncoder().withoutPadding()
                .encodeToString("onlyone".getBytes(StandardCharsets.UTF_8));

        ResponseStatusException withoutSeparator = assertThrows(
                ResponseStatusException.class,
                () -> goalService.list(userId, null, noSeparator, 50)
        );
        assertEquals(HttpStatus.BAD_REQUEST, withoutSeparator.getStatusCode());

        ResponseStatusException invalidBase64 = assertThrows(
                ResponseStatusException.class,
                () -> goalService.list(userId, null, "%%%", 50)
        );
        assertEquals(HttpStatus.BAD_REQUEST, invalidBase64.getStatusCode());
    }

    @Test
    @Story("Расчёт прогресса")
    @DisplayName("Цель без срока не падает, а просроченная активная цель отмечается overdue")
    @Severity(SeverityLevel.NORMAL)
    void handlesMissingAndPastTargetDates() {
        UUID userId = insertUser(uniqueEmail());
        GoalView noDateGoal = goalService.create(
                userId,
                new CreateGoalRequest(
                        "Без срока", null, new BigDecimal("100.00"), "RUB", futureDate()
                )
        );
        jdbc.update(
                "UPDATE savings_goals SET target_date = NULL WHERE id = ?",
                noDateGoal.id()
        );

        GoalView noDate = goalService.view(userId, noDateGoal.id());
        assertNull(noDate.targetDate());
        assertNull(noDate.daysLeft());
        assertNull(noDate.monthsLeft());
        assertFalse(noDate.overdue());

        GoalView overdueGoal = goalService.create(
                userId,
                new CreateGoalRequest(
                        "Просрочена", null, new BigDecimal("100.00"), "RUB", futureDate()
                )
        );
        jdbc.update(
                "UPDATE savings_goals SET target_date = ? WHERE id = ?",
                LocalDate.now(ZoneOffset.UTC).minusDays(1),
                overdueGoal.id()
        );

        GoalView overdue = goalService.view(userId, overdueGoal.id());
        assertTrue(overdue.overdue());
        assertTrue(overdue.daysLeft() < 0);

        GoalView completedGoal = goalService.create(
                userId,
                new CreateGoalRequest(
                        "Завершена", null, new BigDecimal("100.00"), "RUB", futureDate()
                )
        );
        goalService.contribute(
                userId,
                completedGoal.id(),
                "contribution-" + UUID.randomUUID(),
                new ContributionRequest(new BigDecimal("100.00"), null)
        );
        jdbc.update(
                "UPDATE savings_goals SET target_date = ? WHERE id = ?",
                LocalDate.now(ZoneOffset.UTC).minusDays(1),
                completedGoal.id()
        );

        GoalView completed = goalService.view(userId, completedGoal.id());
        assertTrue(completed.achieved());
        assertFalse(completed.overdue());
    }

    @Test
    @Story("Конкурентная идемпотентность")
    @DisplayName("Конфликт уникальности идемпотенции откатывает пополнение")
    @Severity(SeverityLevel.NORMAL)
    void rollsBackContributionOnIdempotencyConflict() {
        UUID userId = insertUser(uniqueEmail());
        GoalView goal = goalService.create(
                userId,
                new CreateGoalRequest(
                        "Цель", null, new BigDecimal("1000.00"), "RUB", futureDate()
                )
        );
        String key = "contribution-" + UUID.randomUUID();
        jdbc.update("""
                INSERT INTO idempotency_records
                    (user_id, operation, resource_id, idempotency_key, request_hash,
                     response_status, response_body, created_at, expires_at)
                VALUES (?, 'goal.contribution', ?, ?, ?, 201, '{}'::jsonb,
                        CURRENT_TIMESTAMP - INTERVAL '2 hours',
                        CURRENT_TIMESTAMP - INTERVAL '1 hour')
                """,
                userId,
                goal.id().toString(),
                key,
                "0".repeat(64)
        );

        assertThrows(
                DataIntegrityViolationException.class,
                () -> goalService.contribute(
                        userId,
                        goal.id(),
                        key,
                        new ContributionRequest(new BigDecimal("100.00"), null)
                )
        );

        Integer contributions = jdbc.queryForObject(
                "SELECT COUNT(*) FROM savings_goal_contributions WHERE savings_goal_id = ?",
                Integer.class,
                goal.id()
        );
        assertEquals(0, contributions);
        assertEquals(
                0,
                new BigDecimal("0.00").compareTo(
                        jdbc.queryForObject(
                                "SELECT saved_amount FROM savings_goals WHERE id = ?",
                                BigDecimal.class,
                                goal.id()
                        )
                )
        );
    }

    private static LocalDate futureDate() {
        return LocalDate.now(ZoneOffset.UTC).plusMonths(6);
    }

    private static String uniqueEmail() {
        return "goal-" + UUID.randomUUID() + "@example.com";
    }
}
