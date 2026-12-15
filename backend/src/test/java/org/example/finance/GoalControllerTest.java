package org.example.finance;

import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import io.qameta.allure.Story;
import org.example.auth.domain.Actor;
import org.example.finance.GoalDtos.ContributionOutcome;
import org.example.finance.GoalDtos.ContributionRequest;
import org.example.finance.GoalDtos.ContributionResponse;
import org.example.finance.GoalDtos.ContributionView;
import org.example.finance.GoalDtos.CreateGoalRequest;
import org.example.finance.GoalDtos.FieldError;
import org.example.finance.GoalDtos.GoalPage;
import org.example.finance.GoalDtos.GoalView;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Epic("Финансовые цели")
@Feature("HTTP API целей")
class GoalControllerTest {

    private GoalService service;
    private GoalController controller;
    private UUID userId;
    private UUID goalId;

    @BeforeEach
    void setUp() {
        service = mock(GoalService.class);
        controller = new GoalController(service);
        userId = UUID.randomUUID();
        goalId = UUID.randomUUID();
    }

    @Test
    @Story("HTTP API целей")
    @DisplayName("Создание и чтение цели делегируются сервису от имени текущего пользователя")
    @Severity(SeverityLevel.CRITICAL)
    void createsAndReadsGoal() {
        CreateGoalRequest request = new CreateGoalRequest(
                "Goal", null, BigDecimal.TEN, "RUB", LocalDate.now().plusDays(10)
        );
        GoalView view = goalView();
        when(service.create(userId, request)).thenReturn(view);
        when(service.view(userId, goalId)).thenReturn(view);

        assertEquals(view, controller.create(new Actor(userId), request));
        assertEquals(view, controller.get(new Actor(userId), goalId));

        verify(service).create(userId, request);
        verify(service).view(userId, goalId);
    }

    @Test
    @Story("HTTP API целей")
    @DisplayName("Список целей передаёт фильтры и лимит сервису")
    @Severity(SeverityLevel.CRITICAL)
    void listsGoals() {
        GoalPage page = new GoalPage(List.of(goalView()), "next");
        when(service.list(userId, "ACTIVE", "cursor", 200)).thenReturn(page);

        assertEquals(page, controller.list(new Actor(userId), "ACTIVE", "cursor", 200));
        verify(service).list(userId, "ACTIVE", "cursor", 200);
    }

    @Test
    @Story("HTTP API целей")
    @DisplayName("Лимит вне диапазона 1..200 отклоняется с HTTP 400")
    @Severity(SeverityLevel.NORMAL)
    void rejectsInvalidLimit() {
        for (int limit : new int[]{0, -1, 201}) {
            ResponseStatusException exception = assertThrows(
                    ResponseStatusException.class,
                    () -> controller.list(new Actor(userId), null, null, limit)
            );
            assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
            assertEquals("limit must be 1..200", exception.getReason());
        }
        verifyNoInteractions(service);
    }

    @Test
    @Story("HTTP API целей")
    @DisplayName("Пустой или отсутствующий Idempotency-Key отклоняется")
    @Severity(SeverityLevel.NORMAL)
    void rejectsMissingIdempotencyKey() {
        ContributionRequest request = new ContributionRequest(BigDecimal.ONE, null);
        for (String key : new String[]{null, "", "   "}) {
            ResponseStatusException exception = assertThrows(
                    ResponseStatusException.class,
                    () -> controller.contribute(new Actor(userId), goalId, key, request)
            );
            assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
            assertEquals("Idempotency-Key required", exception.getReason());
        }
        verifyNoInteractions(service);
    }

    @Test
    @Story("HTTP API целей")
    @DisplayName("Новое пополнение возвращает 201, повтор — 200")
    @Severity(SeverityLevel.CRITICAL)
    void returnsCreatedOrOkDependingOnReplay() {
        ContributionRequest request = new ContributionRequest(BigDecimal.ONE, "note");
        ContributionResponse response = contributionResponse();
        when(service.contribute(userId, goalId, "key", request))
                .thenReturn(new ContributionOutcome(response, false))
                .thenReturn(new ContributionOutcome(response, true));

        ResponseEntity<ContributionResponse> created =
                controller.contribute(new Actor(userId), goalId, "key", request);
        ResponseEntity<ContributionResponse> replayed =
                controller.contribute(new Actor(userId), goalId, "key", request);

        assertEquals(HttpStatus.CREATED, created.getStatusCode());
        assertEquals(response, created.getBody());
        assertEquals(HttpStatus.OK, replayed.getStatusCode());
        assertEquals(response, replayed.getBody());
    }

    @Test
    @Story("HTTP API целей")
    @DisplayName("Ошибка валидации сервиса преобразуется в ValidationErrors с HTTP 400")
    @Severity(SeverityLevel.NORMAL)
    void mapsValidationException() {
        GoalService.ValidationException exception = new GoalService.ValidationException(
                List.of(new FieldError("name", "required"))
        );

        GoalDtos.ValidationErrors errors = controller.onValidation(exception);

        assertEquals(exception.errors, errors.errors());
    }

    private static GoalView goalView() {
        return new GoalView(
                UUID.randomUUID(),
                "Goal",
                null,
                BigDecimal.TEN,
                "RUB",
                LocalDate.now(ZoneOffset.UTC).plusDays(10),
                "ACTIVE",
                OffsetDateTime.now(ZoneOffset.UTC),
                BigDecimal.ZERO,
                BigDecimal.TEN,
                BigDecimal.ZERO,
                10L,
                1,
                BigDecimal.TEN,
                false,
                false
        );
    }

    private static ContributionResponse contributionResponse() {
        return new ContributionResponse(
                new ContributionView(
                        UUID.randomUUID(),
                        BigDecimal.ONE,
                        "note",
                        OffsetDateTime.now(ZoneOffset.UTC)
                ),
                goalView()
        );
    }
}
