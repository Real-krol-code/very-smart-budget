package org.example.finance;

import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import org.example.common.api.ApiException;
import org.example.finance.GoalDtos.ContributionCreate;
import org.example.finance.GoalDtos.GoalCreate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;

import java.time.LocalDate;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

@Epic("Финансовые цели")
@Feature("Накопительные цели")
class GoalServiceTest {

    private GoalService service;

    @BeforeEach
    void setUp() {
        service = new GoalService(mock(JdbcClient.class), mock(PlatformTransactionManager.class), "UTC");
    }

    private ApiException createFails(GoalCreate r) {
        return assertThrows(ApiException.class, () -> service.create(UUID.randomUUID(), r, "key"));
    }

    private static LocalDate future() { return LocalDate.now().plusMonths(6); }

    @Test @DisplayName("Схема: пустое имя -> 400")
    void blankName() {
        ApiException e = createFails(new GoalCreate("  ", 1000L, future()));
        assertEquals(HttpStatus.BAD_REQUEST, e.status());
        assertTrue(e.details().stream().anyMatch(d -> d.field().equals("name")));
    }

    @Test @DisplayName("Схема: имя > 120 -> 400")
    void longName() {
        assertEquals(HttpStatus.BAD_REQUEST, createFails(new GoalCreate("x".repeat(121), 1000L, future())).status());
    }

    @Test @DisplayName("Схема: сумма null/0/отрицательная -> 400")
    void badAmount() {
        assertEquals(HttpStatus.BAD_REQUEST, createFails(new GoalCreate("Ц", null, future())).status());
        assertEquals(HttpStatus.BAD_REQUEST, createFails(new GoalCreate("Ц", 0L, future())).status());
        assertEquals(HttpStatus.BAD_REQUEST, createFails(new GoalCreate("Ц", -1L, future())).status());
    }

    @Test @DisplayName("Схема: дедлайн null -> 400")
    void nullDeadline() {
        assertEquals(HttpStatus.BAD_REQUEST, createFails(new GoalCreate("Ц", 1000L, null)).status());
    }

    @Test @DisplayName("Бизнес: дедлайн в прошлом -> 422 DEADLINE_IN_PAST")
    void pastDeadline() {
        ApiException e = createFails(new GoalCreate("Ц", 1000L, LocalDate.now().minusDays(1)));
        assertEquals(HttpStatus.UNPROCESSABLE_CONTENT, e.status());
        assertTrue(e.details().stream().anyMatch(d -> d.reason().equals("DEADLINE_IN_PAST")));
    }

    @Test @DisplayName("Idempotency-Key обязателен -> 400")
    void missingKey() {
        ApiException e = assertThrows(ApiException.class,
                () -> service.create(UUID.randomUUID(), new GoalCreate("Ц", 1000L, future()), " "));
        assertEquals(HttpStatus.BAD_REQUEST, e.status());
    }

    @Test @DisplayName("Пополнение: сумма null/0 -> 400")
    void badContribution() {
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ApiException.class,
                () -> service.contribute(UUID.randomUUID(), UUID.randomUUID(), "key", new ContributionCreate(null))).status());
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ApiException.class,
                () -> service.contribute(UUID.randomUUID(), UUID.randomUUID(), "key", new ContributionCreate(0L))).status());
    }
}