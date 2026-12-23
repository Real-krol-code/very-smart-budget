package org.example.finance;

import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import io.qameta.allure.Story;
import org.example.auth.domain.Actor;
import org.example.finance.GoalDtos.ContributionCreate;
import org.example.finance.GoalDtos.ContributionResult;
import org.example.finance.GoalDtos.GoalCreate;
import org.example.finance.GoalDtos.GoalView;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Epic("Финансовые цели")
@Feature("API целей")
class GoalControllerTest {

    private GoalService service;
    private GoalController controller;

    private final UUID userId = UUID.randomUUID();
    private final UUID goalId = UUID.randomUUID();
    private final Actor actor = new Actor(userId);

    @BeforeEach
    void setUp() {
        service = mock(GoalService.class);
        controller = new GoalController(service);
    }

    private static GoalView goalView() {
        return new GoalView(UUID.randomUUID(), "Цель", "RUB", 100000L, 0L, 100000L, 0L,
                LocalDate.now().plusMonths(6), 6L, 16667L, "ACTIVE");
    }

    private static ContributionResult contributionResult() {
        return new ContributionResult(UUID.randomUUID(), 10000L, OffsetDateTime.now(), goalView());
    }

    @Test
    @Story("API целей")
    @DisplayName("create делегирует в сервис с ключом идемпотентности")
    @Severity(SeverityLevel.CRITICAL)
    void createDelegates() {
        GoalCreate req = new GoalCreate("Цель", 100000L, LocalDate.now().plusMonths(6));
        GoalView view = goalView();
        when(service.create(userId, req, "key")).thenReturn(view);

        assertEquals(view, controller.create(actor, "key", req));
        verify(service).create(userId, req, "key");
    }

    @Test
    @Story("API целей")
    @DisplayName("list возвращает массив целей пользователя")
    @Severity(SeverityLevel.CRITICAL)
    void listDelegates() {
        List<GoalView> list = List.of(goalView());
        when(service.list(userId)).thenReturn(list);

        assertEquals(list, controller.list(actor));
        verify(service).list(userId);
    }

    @Test
    @Story("API целей")
    @DisplayName("get делегирует просмотр цели")
    @Severity(SeverityLevel.NORMAL)
    void getDelegates() {
        GoalView view = goalView();
        when(service.view(userId, goalId)).thenReturn(view);

        assertEquals(view, controller.get(actor, goalId));
        verify(service).view(userId, goalId);
    }

    @Test
    @Story("API целей")
    @DisplayName("contribute делегирует пополнение с ключом идемпотентности")
    @Severity(SeverityLevel.CRITICAL)
    void contributeDelegates() {
        ContributionCreate req = new ContributionCreate(10000L);
        ContributionResult result = contributionResult();
        when(service.contribute(userId, goalId, "key", req)).thenReturn(result);

        assertEquals(result, controller.contribute(actor, goalId, "key", req));
        verify(service).contribute(userId, goalId, "key", req);
    }
}