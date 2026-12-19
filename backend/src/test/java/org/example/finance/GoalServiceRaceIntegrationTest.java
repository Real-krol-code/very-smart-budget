package org.example.finance;

import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import io.qameta.allure.Story;
import org.example.finance.GoalDtos.ContributionOutcome;
import org.example.finance.GoalDtos.ContributionRequest;
import org.example.finance.GoalDtos.CreateGoalRequest;
import org.example.finance.GoalDtos.GoalView;
import org.example.support.PostgresIntegrationTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.HexFormat;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("integration")
@Epic("Финансовые цели")
@Feature("Идемпотентность пополнения")
class GoalServiceRaceIntegrationTest extends PostgresIntegrationTest {

    @Autowired
    private GoalService goalService;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Test
    @Story("Конкурентная идемпотентность")
    @DisplayName("После конфликта уникальности ключа возвращается сохранённый ответ")
    @Severity(SeverityLevel.CRITICAL)
    void replaysContributionAfterConcurrentIdempotencyConflict() throws Exception {
        UUID userId = insertUser(uniqueEmail());
        GoalView goal = goalService.create(
                userId,
                new CreateGoalRequest(
                        "Цель",
                        null,
                        new BigDecimal("1000.00"),
                        "RUB",
                        LocalDate.now(ZoneOffset.UTC).plusMonths(6)
                )
        );
        String key = "race-" + UUID.randomUUID();
        ContributionRequest request =
                new ContributionRequest(new BigDecimal("100.00"), "first");
        String requestHash = hash(goal.id(), request.amount(), request.note());
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch inserted = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        try {
            Future<?> holder = executor.submit(() -> transaction.executeWithoutResult(status -> {
                jdbc.update("""
                                INSERT INTO idempotency_records
                                    (user_id, operation, resource_id, idempotency_key,
                                     request_hash, response_status, response_body,
                                     created_at, expires_at)
                                VALUES (?, 'goal.contribution', ?, ?, ?, 201,
                                        '{"contribution":null,"goal":null}'::jsonb,
                                        CURRENT_TIMESTAMP,
                                        CURRENT_TIMESTAMP + INTERVAL '1 hour')
                                """,
                        userId,
                        goal.id().toString(),
                        key,
                        requestHash
                );
                inserted.countDown();
                try {
                    if (!release.await(10, TimeUnit.SECONDS)) {
                        status.setRollbackOnly();
                    }
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                    status.setRollbackOnly();
                }
            }));
            assertTrue(inserted.await(5, TimeUnit.SECONDS));
            Future<ContributionOutcome> contender = executor.submit(
                    () -> goalService.contribute(userId, goal.id(), key, request)
            );
            assertTrue(
                    awaitLockedContender(),
                    "второй запрос должен ждать уникальный ключ идемпотентности"
            );
            release.countDown();
            holder.get(10, TimeUnit.SECONDS);
            ContributionOutcome outcome = contender.get(10, TimeUnit.SECONDS);

            assertTrue(outcome.replayed());
            Integer contributions = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM savings_goal_contributions WHERE savings_goal_id = ?",
                    Integer.class,
                    goal.id()
            );
            assertEquals(0, contributions);
        } finally {
            release.countDown();
            executor.shutdownNow();
        }
    }

    private boolean awaitLockedContender() throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (System.nanoTime() < deadline) {
            Integer waiting = jdbc.queryForObject("""
                    SELECT COUNT(*) FROM pg_stat_activity
                    WHERE datname = current_database()
                      AND wait_event_type = 'Lock'
                      AND query LIKE '%idempotency_records%'
                    """, Integer.class);
            if (waiting != null && waiting > 0) {
                return true;
            }
            Thread.sleep(25);
        }
        return false;
    }

    private static String hash(UUID goalId, BigDecimal amount, String note)
            throws Exception {
        String material = goalId
                + "|"
                + amount.stripTrailingZeros().toPlainString()
                + "|"
                + (note == null ? "" : note);
        return HexFormat.of().formatHex(
                MessageDigest.getInstance("SHA-256")
                        .digest(material.getBytes(StandardCharsets.UTF_8))
        );
    }

    private static String uniqueEmail() {
        return "goal-race-" + UUID.randomUUID() + "@example.com";
    }
}
