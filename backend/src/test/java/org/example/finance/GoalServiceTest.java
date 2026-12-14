package org.example.finance;

import org.example.finance.GoalDtos.ContributionRequest;
import org.example.finance.GoalDtos.CreateGoalRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

class GoalServiceTest {

    private GoalService service;

    @BeforeEach
    void setUp() {
        service = new GoalService(mock(JdbcClient.class), mock(PlatformTransactionManager.class));
    }

    private static List<String> fields(GoalService.ValidationException e) {
        return e.errors.stream().map(GoalDtos.FieldError::field).toList();
    }

    private GoalService.ValidationException createFails(CreateGoalRequest r) {
        return assertThrows(GoalService.ValidationException.class, () -> service.create(UUID.randomUUID(), r));
    }

    @Test @DisplayName("UC-09 А1: пустое имя")
    void blankName() {
        assertTrue(fields(createFails(new CreateGoalRequest("  ", null, new BigDecimal("1000"), "RUB",
                LocalDate.now().plusDays(10)))).contains("name"));
    }

    @Test @DisplayName("UC-09 А1: имя длиннее 150")
    void longName() {
        assertTrue(fields(createFails(new CreateGoalRequest("x".repeat(151), null, new BigDecimal("1000"), "RUB",
                LocalDate.now().plusDays(10)))).contains("name"));
    }

    @Test @DisplayName("UC-09 А2: сумма ноль/отрицательная/не NUMERIC(19,4)")
    void badAmount() {
        assertTrue(fields(createFails(new CreateGoalRequest("Ц", null, BigDecimal.ZERO, "RUB",
                LocalDate.now().plusDays(10)))).contains("targetAmount"));
        assertTrue(fields(createFails(new CreateGoalRequest("Ц", null, new BigDecimal("-1"), "RUB",
                LocalDate.now().plusDays(10)))).contains("targetAmount"));
        assertTrue(fields(createFails(new CreateGoalRequest("Ц", null, new BigDecimal("10.00001"), "RUB",
                LocalDate.now().plusDays(10)))).contains("targetAmount"));
        assertTrue(fields(createFails(new CreateGoalRequest("Ц", null, new BigDecimal("1234567890123456"), "RUB",
                LocalDate.now().plusDays(10)))).contains("targetAmount"));
    }

    @Test @DisplayName("UC-09: валюта не ISO-3")
    void badCurrency() {
        assertTrue(fields(createFails(new CreateGoalRequest("Ц", null, new BigDecimal("10"), "rub",
                LocalDate.now().plusDays(10)))).contains("currency"));
        assertTrue(fields(createFails(new CreateGoalRequest("Ц", null, new BigDecimal("10"), "RU",
                LocalDate.now().plusDays(10)))).contains("currency"));
    }

    @Test @DisplayName("UC-09 А3: дедлайн сегодня/в прошлом")
    void badDeadline() {
        assertTrue(fields(createFails(new CreateGoalRequest("Ц", null, new BigDecimal("10"), "RUB",
                LocalDate.now()))).contains("targetDate"));
        assertTrue(fields(createFails(new CreateGoalRequest("Ц", null, new BigDecimal("10"), "RUB",
                LocalDate.now().minusDays(1)))).contains("targetDate"));
    }

    @Test @DisplayName("UC-09 А1: все обязательные поля сразу")
    void allMissing() {
        assertTrue(fields(createFails(new CreateGoalRequest(null, null, null, null, null)))
                .containsAll(List.of("name", "targetAmount", "currency", "targetDate")));
    }

    @Test @DisplayName("UC-16 А1: некорректная сумма пополнения")
    void badContribution() {
        var e = assertThrows(GoalService.ValidationException.class,
                () -> service.contribute(UUID.randomUUID(), UUID.randomUUID(), "key",
                        new ContributionRequest(new BigDecimal("-5"), null)));
        assertTrue(fields(e).contains("amount"));
        var zero = assertThrows(GoalService.ValidationException.class,
                () -> service.contribute(UUID.randomUUID(), UUID.randomUUID(), "key",
                        new ContributionRequest(BigDecimal.ZERO, null)));
        assertTrue(fields(zero).contains("amount"));
    }
}
