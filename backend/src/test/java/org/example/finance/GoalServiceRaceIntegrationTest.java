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

import java.time.LocalDate;
import java.time.ZoneOffset;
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
}