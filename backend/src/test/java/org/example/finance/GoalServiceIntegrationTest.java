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
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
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

    private static LocalDate futureDate() {
        return LocalDate.now(ZoneOffset.UTC).plusMonths(6);
    }

    private static String uniqueEmail() {
        return "goal-" + UUID.randomUUID() + "@example.com";
    }
}
