package org.example.finance;

import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import io.qameta.allure.Story;
import org.example.common.api.ApiException;
import org.example.finance.GoalDtos.ContributionCreate;
import org.example.finance.GoalDtos.GoalCreate;
import org.example.finance.GoalDtos.GoalView;
import org.example.support.PostgresIntegrationTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("integration")
@Epic("Финансовые цели")
@Feature("Накопительные цели")
class GoalServiceIntegrationTest extends PostgresIntegrationTest {

    @Autowired
    private GoalService goalService;

    private static LocalDate futureDate() { return LocalDate.now(ZoneOffset.UTC).plusMonths(6); }
    private static String uniqueEmail() { return "goal-" + UUID.randomUUID() + "@example.com"; }
    private static String key() { return "k-" + UUID.randomUUID(); }

    private static boolean hasReason(ApiException e, String reason) {
        return e.details().stream().anyMatch(d -> reason.equals(d.reason()));
    }

    @Test
    @Story("Создание цели и пополнения")
    @DisplayName("Цель накапливает взносы и получает ACHIEVED при достижении суммы")
    @Severity(SeverityLevel.BLOCKER)
    void tracksGoalProgressUntilAchieved() {
        UUID userId = insertUser(uniqueEmail());
        GoalView created = goalService.create(userId, new GoalCreate("Отпуск", 100000L, futureDate()), key());

        assertEquals("ACTIVE", created.status());
        assertEquals(0, created.savedMinor());
        assertEquals(0, created.progressBasisPoints());
        assertEquals(100000, created.remainingMinor());

        var first = goalService.contribute(userId, created.id(), key(), new ContributionCreate(25000L));
        assertEquals(25000, first.goal().savedMinor());
        assertEquals(2500, first.goal().progressBasisPoints());
        assertEquals(75000, first.goal().remainingMinor());

        var second = goalService.contribute(userId, created.id(), key(), new ContributionCreate(75000L));
        assertEquals("ACHIEVED", second.goal().status());
        assertEquals(10000, second.goal().progressBasisPoints());
        assertEquals(0, second.goal().remainingMinor());
        assertEquals(0L, second.goal().recommendedMonthlyMinor());

        ApiException e = assertThrows(ApiException.class,
                () -> goalService.contribute(userId, created.id(), key(), new ContributionCreate(1L)));
        assertEquals(HttpStatus.UNPROCESSABLE_CONTENT, e.status());
        assertTrue(hasReason(e, "GOAL_NOT_ACTIVE"));
    }

    @Test
    @Story("Список целей")
    @DisplayName("Список целей — массив только своих целей; чужая цель 404")
    @Severity(SeverityLevel.CRITICAL)
    void listsOnlyOwnGoals() {
        UUID userId = insertUser(uniqueEmail());
        UUID otherUserId = insertUser(uniqueEmail());
        for (String name : new String[]{"Цель 1", "Цель 2", "Цель 3"})
            goalService.create(userId, new GoalCreate(name, 50000L, futureDate()), key());
        UUID otherGoal = goalService.create(otherUserId, new GoalCreate("Чужая цель", 10000L, futureDate()), key()).id();

        List<GoalView> list = goalService.list(userId);
        assertEquals(3, list.size());
        assertTrue(list.stream().noneMatch(g -> g.id().equals(otherGoal)));

        ApiException notFound = assertThrows(ApiException.class, () -> goalService.view(userId, otherGoal));
        assertEquals(HttpStatus.NOT_FOUND, notFound.status());
    }

    @Test
    @Story("Валидация цели")
    @DisplayName("Нарушение схемы отклоняется с 400 и деталями по полю")
    @Severity(SeverityLevel.NORMAL)
    void rejectsInvalidGoalSchema() {
        UUID userId = insertUser(uniqueEmail());
        ApiException e = assertThrows(ApiException.class,
                () -> goalService.create(userId, new GoalCreate(" ", 1000L, futureDate()), key()));
        assertEquals(HttpStatus.BAD_REQUEST, e.status());
        assertTrue(e.details().stream().anyMatch(d -> "name".equals(d.field())));
    }

    @Test
    @Story("Валидация цели")
    @DisplayName("Дедлайн в прошлом отклоняется с 422 DEADLINE_IN_PAST")
    @Severity(SeverityLevel.NORMAL)
    void rejectsPastDeadline() {
        UUID userId = insertUser(uniqueEmail());
        ApiException e = assertThrows(ApiException.class,
                () -> goalService.create(userId,
                        new GoalCreate("Цель", 1000L, LocalDate.now(ZoneOffset.UTC).minusDays(1)), key()));
        assertEquals(HttpStatus.UNPROCESSABLE_CONTENT, e.status());
        assertTrue(hasReason(e, "DEADLINE_IN_PAST"));
    }

    @Test
    @Story("Идемпотентность пополнения")
    @DisplayName("Повтор ключа возвращает сохранённый ответ, другое тело отклоняется 409")
    @Severity(SeverityLevel.NORMAL)
    void replaysContributionAndRejectsDifferentPayload() {
        UUID userId = insertUser(uniqueEmail());
        GoalView goal = goalService.create(userId, new GoalCreate("Цель", 100000L, futureDate()), key());
        String k = key();
        ContributionRequestLike req = new ContributionRequestLike(10000L);

        var first = goalService.contribute(userId, goal.id(), k, new ContributionCreate(req.amountMinor));
        var replay = goalService.contribute(userId, goal.id(), k, new ContributionCreate(req.amountMinor));
        assertEquals(first.contributionId(), replay.contributionId());
        assertEquals(first.goal().savedMinor(), replay.goal().savedMinor());

        ApiException conflict = assertThrows(ApiException.class,
                () -> goalService.contribute(userId, goal.id(), k, new ContributionCreate(20000L)));
        assertEquals(HttpStatus.CONFLICT, conflict.status());
    }

    private record ContributionRequestLike(long amountMinor) {}

    @Test
    @Story("Идемпотентность пополнения")
    @DisplayName("Повреждённое сохранённое тело ответа приводит к IllegalStateException")
    @Severity(SeverityLevel.NORMAL)
    void wrapsCorruptedIdempotencyPayload() {
        UUID userId = insertUser(uniqueEmail());
        GoalView goal = goalService.create(userId, new GoalCreate("Цель", 100000L, futureDate()), key());
        String k = key();
        goalService.contribute(userId, goal.id(), k, new ContributionCreate(10000L));
        jdbc.update("""
                UPDATE idempotency_records SET response_body = '[]'::jsonb
                WHERE user_id = ? AND operation = 'goal.contribution'
                  AND resource_id = ? AND idempotency_key = ?
                """, userId, goal.id().toString(), k);

        assertThrows(IllegalStateException.class,
                () -> goalService.contribute(userId, goal.id(), k, new ContributionCreate(10000L)));
    }

    @Test
    @Story("Валидация пополнения")
    @DisplayName("Пополнение сверх остатка отклоняется с 422 AMOUNT_EXCEEDS_REMAINING")
    @Severity(SeverityLevel.NORMAL)
    void rejectsContributionExceedingRemaining() {
        UUID userId = insertUser(uniqueEmail());
        GoalView goal = goalService.create(userId, new GoalCreate("Цель", 10000L, futureDate()), key());

        ApiException e = assertThrows(ApiException.class,
                () -> goalService.contribute(userId, goal.id(), key(), new ContributionCreate(10001L)));
        assertEquals(HttpStatus.UNPROCESSABLE_CONTENT, e.status());
        assertTrue(hasReason(e, "AMOUNT_EXCEEDS_REMAINING"));
    }

    @Test
    @Story("Список целей")
    @DisplayName("Список возвращает все цели пользователя массивом")
    @Severity(SeverityLevel.NORMAL)
    void listsAllOwnGoals() {
        UUID userId = insertUser(uniqueEmail());
        goalService.create(userId, new GoalCreate("Цель", 50000L, futureDate()), key());
        List<GoalView> list = goalService.list(userId);
        assertEquals(1, list.size());
    }

    @Test
    @Story("Расчёт прогресса")
    @DisplayName("Просроченная недостигнутая цель = OVERDUE (взнос null), достигнутая = ACHIEVED")
    @Severity(SeverityLevel.NORMAL)
    void handlesOverdueAndAchievedDates() {
        UUID userId = insertUser(uniqueEmail());

        GoalView overdueGoal = goalService.create(userId, new GoalCreate("Просрочена", 10000L, futureDate()), key());
        jdbc.update("UPDATE savings_goals SET target_date = ? WHERE id = ?",
                LocalDate.now(ZoneOffset.UTC).minusDays(1), overdueGoal.id());
        GoalView overdue = goalService.view(userId, overdueGoal.id());
        assertEquals("OVERDUE", overdue.status());
        assertEquals(0, overdue.remainingMonths());
        assertNull(overdue.recommendedMonthlyMinor());
        ApiException e = assertThrows(ApiException.class,
                () -> goalService.contribute(userId, overdueGoal.id(), key(), new ContributionCreate(1L)));
        assertEquals(HttpStatus.UNPROCESSABLE_CONTENT, e.status());
        assertTrue(hasReason(e, "GOAL_NOT_ACTIVE"));

        GoalView completedGoal = goalService.create(userId, new GoalCreate("Завершена", 10000L, futureDate()), key());
        goalService.contribute(userId, completedGoal.id(), key(), new ContributionCreate(10000L));
        jdbc.update("UPDATE savings_goals SET target_date = ? WHERE id = ?",
                LocalDate.now(ZoneOffset.UTC).minusDays(1), completedGoal.id());
        GoalView completed = goalService.view(userId, completedGoal.id());
        assertEquals("ACHIEVED", completed.status());
        assertEquals(0L, completed.recommendedMonthlyMinor());
    }

    @Test
    @Story("Расчёт прогресса")
    @DisplayName("Унаследованная цель без дедлайна остаётся активной и доступной для пополнения")
    @Severity(SeverityLevel.NORMAL)
    void handlesLegacyGoalWithoutDeadline() {
        UUID userId = insertUser(uniqueEmail());
        GoalView goal = goalService.create(userId, new GoalCreate("Без срока", 10000L, futureDate()), key());
        jdbc.update("UPDATE savings_goals SET target_date = NULL WHERE id = ?", goal.id());

        GoalView view = goalService.view(userId, goal.id());
        assertEquals("ACTIVE", view.status());
        assertEquals(0, view.remainingMonths());
        assertEquals(10000L, view.recommendedMonthlyMinor());

        var contribution = goalService.contribute(userId, goal.id(), key(),
                new ContributionCreate(1000L));
        assertEquals("ACTIVE", contribution.goal().status());
        assertEquals(1000L, contribution.goal().savedMinor());
    }

    @Test
    @Story("Идемпотентность создания")
    @DisplayName("Повтор ключа создания возвращает ту же цель, другое тело 409")
    @Severity(SeverityLevel.NORMAL)
    void createIdempotencyReplayAndConflict() {
        UUID userId = insertUser(uniqueEmail());
        String k = key();
        GoalCreate req = new GoalCreate("Цель", 100000L, futureDate());
        GoalView first = goalService.create(userId, req, k);
        GoalView replay = goalService.create(userId, req, k);
        assertEquals(first.id(), replay.id());

        ApiException conflict = assertThrows(ApiException.class,
                () -> goalService.create(userId, new GoalCreate("Цель", 200000L, futureDate()), k));
        assertEquals(HttpStatus.CONFLICT, conflict.status());
    }

    @Test
    @Story("Идемпотентность создания")
    @DisplayName("Просроченная запись ключа создания вызывает конфликт и не оставляет цель")
    @Severity(SeverityLevel.NORMAL)
    void expiredCreateIdempotencyRecordIsNotReplayed() {
        UUID userId = insertUser(uniqueEmail());
        String k = key();
        jdbc.update("""
                INSERT INTO idempotency_records
                    (user_id, operation, resource_id, idempotency_key, request_hash,
                     response_status, response_body, created_at, expires_at)
                VALUES (?, 'goal.create', 'goals', ?, ?, 201, '{}'::jsonb,
                        CURRENT_TIMESTAMP - INTERVAL '2 hours',
                        CURRENT_TIMESTAMP - INTERVAL '1 hour')
                """, userId, k, "0".repeat(64));

        assertThrows(DataIntegrityViolationException.class,
                () -> goalService.create(userId, new GoalCreate("Цель", 100000L, futureDate()), k));

        assertEquals(0, jdbc.queryForObject(
                "SELECT COUNT(*) FROM savings_goals WHERE user_id = ?", Integer.class, userId));
    }

    @Test
    @Story("Расчёт прогресса")
    @DisplayName("Дедлайн сегодня разрешён; оставшиеся месяцы и взнос по календарю")
    @Severity(SeverityLevel.NORMAL)
    void todayDeadlineAndCalendarMonths() {
        UUID userId = insertUser(uniqueEmail());
        GoalView today = goalService.create(userId,
                new GoalCreate("Сегодня", 10000L, LocalDate.now(ZoneOffset.UTC)), key());
        assertEquals("ACTIVE", today.status());
        assertEquals(0, today.remainingMonths());
        assertEquals(10000L, today.recommendedMonthlyMinor());

        GoalView halfYear = goalService.create(userId, new GoalCreate("Полгода", 100000L, futureDate()), key());
        assertEquals(6, halfYear.remainingMonths());
        assertEquals(16667L, halfYear.recommendedMonthlyMinor()); // ceil(100000/6)
    }

    @Test
    @Story("Расчёт прогресса")
    @DisplayName("Прогресс в базисных пунктах округляется вниз")
    @Severity(SeverityLevel.NORMAL)
    void progressBasisPointsFloor() {
        UUID userId = insertUser(uniqueEmail());
        GoalView goal = goalService.create(userId, new GoalCreate("Треть", 300000L, futureDate()), key());
        var r = goalService.contribute(userId, goal.id(), key(), new ContributionCreate(100000L));
        assertEquals(3333, r.goal().progressBasisPoints());
    }

    @Test
    @Story("Конкурентная идемпотентность")
    @DisplayName("Конфликт уникальности идемпотентности откатывает пополнение")
    @Severity(SeverityLevel.NORMAL)
    void rollsBackContributionOnIdempotencyConflict() {
        UUID userId = insertUser(uniqueEmail());
        GoalView goal = goalService.create(userId, new GoalCreate("Цель", 100000L, futureDate()), key());
        String k = key();
        jdbc.update("""
                INSERT INTO idempotency_records
                    (user_id, operation, resource_id, idempotency_key, request_hash,
                     response_status, response_body, created_at, expires_at)
                VALUES (?, 'goal.contribution', ?, ?, ?, 201, '{}'::jsonb,
                        CURRENT_TIMESTAMP - INTERVAL '2 hours',
                        CURRENT_TIMESTAMP - INTERVAL '1 hour')
                """, userId, goal.id().toString(), k, "0".repeat(64));

        assertThrows(DataIntegrityViolationException.class,
                () -> goalService.contribute(userId, goal.id(), k, new ContributionCreate(10000L)));

        Integer contributions = jdbc.queryForObject(
                "SELECT COUNT(*) FROM savings_goal_contributions WHERE savings_goal_id = ?",
                Integer.class, goal.id());
        assertEquals(0, contributions);
        assertEquals(0, new BigDecimal("0.00").compareTo(
                jdbc.queryForObject("SELECT saved_amount FROM savings_goals WHERE id = ?",
                        BigDecimal.class, goal.id())));
    }
}
