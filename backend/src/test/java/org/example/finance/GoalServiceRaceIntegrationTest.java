package org.example.finance;

import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import io.qameta.allure.Story;
import org.example.common.api.ApiException;
import org.example.finance.GoalDtos.ContributionCreate;
import org.example.finance.GoalDtos.ContributionResult;
import org.example.finance.GoalDtos.GoalCreate;
import org.example.finance.GoalDtos.GoalView;
import org.example.support.PostgresIntegrationTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;

import javax.sql.DataSource;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;

@Tag("integration")
@Epic("Финансовые цели")
@Feature("Конкурентные пополнения")
class GoalServiceRaceIntegrationTest extends PostgresIntegrationTest {

    @Autowired
    private GoalService goalService;

    @Autowired
    private DataSource dataSource;

    private static LocalDate future() { return LocalDate.now(ZoneOffset.UTC).plusMonths(6); }
    private static String uniqueEmail() { return "goal-" + UUID.randomUUID() + "@example.com"; }
    private static String key() { return "k-" + UUID.randomUUID(); }

    @Test
    @Story("Конкурентные пополнения")
    @DisplayName("Один ключ параллельно: одна вставка, оба ответа совпадают")
    @Severity(SeverityLevel.CRITICAL)
    void sameKeyConcurrentContributionsSingleInsert() throws Exception {
        UUID userId = insertUser(uniqueEmail());
        GoalView goal = goalService.create(userId, new GoalCreate("Цель", 100000L, future()), key());
        String k = key();
        ContributionCreate req = new ContributionCreate(10000L);

        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        Callable<ContributionResult> task = () -> {
            start.await();
            return goalService.contribute(userId, goal.id(), k, req);
        };
        Future<ContributionResult> a = executor.submit(task);
        Future<ContributionResult> b = executor.submit(task);
        start.countDown();
        ContributionResult ra = a.get(10, TimeUnit.SECONDS);
        ContributionResult rb = b.get(10, TimeUnit.SECONDS);
        executor.shutdown();

        assertEquals(ra.contributionId(), rb.contributionId());
        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM savings_goal_contributions WHERE savings_goal_id = ?",
                Integer.class, goal.id());
        assertEquals(1, count);
        assertEquals(10000, goalService.view(userId, goal.id()).savedMinor());
    }

    @Test
    @Story("Конкурентные пополнения")
    @DisplayName("Параллельные пополнения сверх остатка: одно успешно, второе 422")
    @Severity(SeverityLevel.CRITICAL)
    void concurrentOverRemainingOneWins() throws Exception {
        UUID userId = insertUser(uniqueEmail());
        GoalView goal = goalService.create(userId, new GoalCreate("Цель", 10000L, future()), key());

        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        Callable<ContributionResult> task = () -> {
            start.await();
            return goalService.contribute(userId, goal.id(), key(), new ContributionCreate(8000L));
        };
        Future<ContributionResult> a = executor.submit(task);
        Future<ContributionResult> b = executor.submit(task);
        start.countDown();

        int ok = 0, rejected = 0;
        for (Future<ContributionResult> f : List.of(a, b)) {
            try {
                f.get(10, TimeUnit.SECONDS);
                ok++;
            } catch (ExecutionException e) {
                if (e.getCause() instanceof ApiException ae
                        && ae.status() == HttpStatus.UNPROCESSABLE_CONTENT) {
                    rejected++;
                } else {
                    throw e;
                }
            }
        }
        executor.shutdown();

        assertEquals(1, ok);
        assertEquals(1, rejected);
        assertEquals(8000, goalService.view(userId, goal.id()).savedMinor());
    }

    @Test
    @Story("Конкурентная идемпотентность")
    @DisplayName("Создание с одним ключом: проигравший гонку читает ответ победителя")
    @Severity(SeverityLevel.CRITICAL)
    void concurrentCreateSameKeyReplaysCommittedWinner() throws Exception {
        UUID userId = insertUser(uniqueEmail());
        UUID storedGoalId = UUID.randomUUID();
        String name = "Конкурентная цель";
        long target = 100000L;
        LocalDate deadline = future();
        String key = key();
        String hash = sha256(name + "|" + target + "|" + deadline);
        String responseBody = """
                {"id":"%s","name":"%s","currency":"RUB","targetMinor":%d,"savedMinor":0,
                 "remainingMinor":%d,"progressBasisPoints":0,"deadline":"%s",
                 "remainingMonths":6,"recommendedMonthlyMinor":%d,"status":"ACTIVE"}
                """.formatted(storedGoalId, name, target, target, deadline, (target + 5) / 6);

        ExecutorService executor = Executors.newSingleThreadExecutor();
        Connection blocker = dataSource.getConnection();
        try {
            blocker.setAutoCommit(false);
            try (PreparedStatement insertGoal = blocker.prepareStatement("""
                    INSERT INTO savings_goals
                        (id, user_id, name, target_amount, currency_code, target_date, saved_amount)
                    VALUES (?, ?, ?, ?, 'RUB', ?, 0)
                    """)) {
                insertGoal.setObject(1, storedGoalId);
                insertGoal.setObject(2, userId);
                insertGoal.setString(3, name);
                insertGoal.setBigDecimal(4, BigDecimal.valueOf(target, 2));
                insertGoal.setObject(5, deadline);
                insertGoal.executeUpdate();
            }
            try (PreparedStatement insertIdem = blocker.prepareStatement("""
                    INSERT INTO idempotency_records
                        (user_id, operation, resource_id, idempotency_key, request_hash,
                         response_status, response_body, expires_at)
                    VALUES (?, 'goal.create', 'goals', ?, ?, 201, CAST(? AS jsonb),
                            CURRENT_TIMESTAMP + INTERVAL '24 hours')
                    """)) {
                insertIdem.setObject(1, userId);
                insertIdem.setString(2, key);
                insertIdem.setString(3, hash);
                insertIdem.setString(4, responseBody);
                insertIdem.executeUpdate();
            }

            Future<GoalView> future = executor.submit(() -> goalService.create(
                    userId, new GoalCreate(name, target, deadline), key));
            awaitDatabaseLock("%INSERT INTO idempotency_records%");
            blocker.commit();

            GoalView replayed = future.get(10, TimeUnit.SECONDS);
            assertEquals(storedGoalId, replayed.id());
            assertEquals(1, jdbc.queryForObject(
                    "SELECT COUNT(*) FROM savings_goals WHERE user_id = ?",
                    Integer.class, userId));
        } finally {
            blocker.close();
            executor.shutdownNow();
        }
    }

    @Test
    @Story("Конкурентная идемпотентность")
    @DisplayName("Пополнение с одним ключом: проигравший гонку читает ответ победителя")
    @Severity(SeverityLevel.CRITICAL)
    void concurrentContributionSameKeyReplaysCommittedWinner() throws Exception {
        UUID userId = insertUser(uniqueEmail());
        GoalView goal = goalService.create(userId, new GoalCreate("Цель", 100000L, future()), key());
        long amount = 10000L;
        long savedAfterWinner = goal.savedMinor() + amount;
        UUID contributionId = UUID.randomUUID();
        String key = key();
        OffsetDateTime createdAt = OffsetDateTime.now(ZoneOffset.UTC).truncatedTo(ChronoUnit.SECONDS);
        String responseBody = """
                {"contributionId":"%s","amountMinor":%d,"createdAt":"%s",
                 "goal":{"id":"%s","name":"%s","currency":"RUB","targetMinor":%d,
                 "savedMinor":%d,"remainingMinor":%d,"progressBasisPoints":1000,
                 "deadline":"%s","remainingMonths":%d,"recommendedMonthlyMinor":%d,
                 "status":"ACTIVE"}}
                """.formatted(contributionId, amount, createdAt, goal.id(), goal.name(),
                goal.targetMinor(), savedAfterWinner, goal.targetMinor() - savedAfterWinner,
                goal.deadline(), goal.remainingMonths(), goal.recommendedMonthlyMinor());
        String hash = sha256(goal.id() + "|" + amount);

        ExecutorService executor = Executors.newSingleThreadExecutor();
        Connection blocker = dataSource.getConnection();
        try {
            blocker.setAutoCommit(false);
            try (PreparedStatement updateGoal = blocker.prepareStatement("""
                    UPDATE savings_goals SET saved_amount = ?, updated_at = CURRENT_TIMESTAMP
                    WHERE id = ?
                    """)) {
                updateGoal.setBigDecimal(1, BigDecimal.valueOf(savedAfterWinner, 2));
                updateGoal.setObject(2, goal.id());
                updateGoal.executeUpdate();
            }
            try (PreparedStatement insertContribution = blocker.prepareStatement("""
                    INSERT INTO savings_goal_contributions (id, savings_goal_id, user_id, amount)
                    VALUES (?, ?, ?, ?)
                    """)) {
                insertContribution.setObject(1, contributionId);
                insertContribution.setObject(2, goal.id());
                insertContribution.setObject(3, userId);
                insertContribution.setBigDecimal(4, BigDecimal.valueOf(amount, 2));
                insertContribution.executeUpdate();
            }
            try (PreparedStatement insertIdem = blocker.prepareStatement("""
                    INSERT INTO idempotency_records
                        (user_id, operation, resource_id, idempotency_key, request_hash,
                         response_status, response_body, expires_at)
                    VALUES (?, 'goal.contribution', ?, ?, ?, 201, CAST(? AS jsonb),
                            CURRENT_TIMESTAMP + INTERVAL '24 hours')
                    """)) {
                insertIdem.setObject(1, userId);
                insertIdem.setString(2, goal.id().toString());
                insertIdem.setString(3, key);
                insertIdem.setString(4, hash);
                insertIdem.setString(5, responseBody);
                insertIdem.executeUpdate();
            }

            Future<org.example.finance.GoalDtos.ContributionResult> future =
                    executor.submit(() -> goalService.contribute(
                            userId, goal.id(), key, new ContributionCreate(amount)));
            awaitDatabaseLock("%FROM savings_goals%");
            blocker.commit();

            var replayed = future.get(10, TimeUnit.SECONDS);
            assertEquals(contributionId, replayed.contributionId());
            assertEquals(savedAfterWinner, replayed.goal().savedMinor());
            assertEquals(1, jdbc.queryForObject(
                    "SELECT COUNT(*) FROM savings_goal_contributions WHERE savings_goal_id = ?",
                    Integer.class, goal.id()));
        } finally {
            blocker.close();
            executor.shutdownNow();
        }
    }

    private void awaitDatabaseLock(String queryPattern) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (System.nanoTime() < deadline) {
            Integer waiting = jdbc.queryForObject("""
                    SELECT COUNT(*) FROM pg_stat_activity
                    WHERE datname = current_database()
                      AND wait_event_type = 'Lock'
                      AND pid <> pg_backend_pid()
                      AND query ILIKE ?
                    """, Integer.class, queryPattern);
            if (waiting != null && waiting > 0) {
                return;
            }
            Thread.sleep(20);
        }
        throw new AssertionError("goal operation did not block on " + queryPattern);
    }

    private static String sha256(String value) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(value.getBytes(StandardCharsets.UTF_8)));
    }
}
