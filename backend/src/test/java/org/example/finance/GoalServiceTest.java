package org.example.finance;

import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import io.qameta.allure.Story;
import org.example.finance.GoalDtos.ContributionRequest;
import org.example.finance.GoalDtos.CreateGoalRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;

import java.math.BigDecimal;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

@Epic("Финансовые цели")
@Feature("Накопительные цели")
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
    @Story("Накопительные цели")
    @Severity(SeverityLevel.NORMAL)
    void blankName() {
        assertTrue(fields(createFails(new CreateGoalRequest("  ", null, new BigDecimal("1000"), "RUB",
                LocalDate.now().plusDays(10)))).contains("name"));
    }

    @Test @DisplayName("UC-09 А1: имя длиннее 150")
    @Story("Накопительные цели")
    @Severity(SeverityLevel.CRITICAL)
    void longName() {
        assertTrue(fields(createFails(new CreateGoalRequest("x".repeat(151), null, new BigDecimal("1000"), "RUB",
                LocalDate.now().plusDays(10)))).contains("name"));
    }

    @Test @DisplayName("UC-09 А2: сумма ноль/отрицательная/не NUMERIC(19,4)")
    @Story("Накопительные цели")
    @Severity(SeverityLevel.NORMAL)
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
    @Story("Накопительные цели")
    @Severity(SeverityLevel.NORMAL)
    void badCurrency() {
        assertTrue(fields(createFails(new CreateGoalRequest("Ц", null, new BigDecimal("10"), "rub",
                LocalDate.now().plusDays(10)))).contains("currency"));
        assertTrue(fields(createFails(new CreateGoalRequest("Ц", null, new BigDecimal("10"), "RU",
                LocalDate.now().plusDays(10)))).contains("currency"));
    }

    @Test @DisplayName("UC-09 А3: дедлайн сегодня/в прошлом")
    @Story("Накопительные цели")
    @Severity(SeverityLevel.NORMAL)
    void badDeadline() {
        assertTrue(fields(createFails(new CreateGoalRequest("Ц", null, new BigDecimal("10"), "RUB",
                LocalDate.now()))).contains("targetDate"));
        assertTrue(fields(createFails(new CreateGoalRequest("Ц", null, new BigDecimal("10"), "RUB",
                LocalDate.now().minusDays(1)))).contains("targetDate"));
    }

    @Test @DisplayName("UC-09 А1: все обязательные поля сразу")
    @Story("Накопительные цели")
    @Severity(SeverityLevel.NORMAL)
    void allMissing() {
        assertTrue(fields(createFails(new CreateGoalRequest(null, null, null, null, null)))
                .containsAll(List.of("name", "targetAmount", "currency", "targetDate")));
    }

    @Test @DisplayName("UC-16 А1: некорректная сумма пополнения")
    @Story("Накопительные цели")
    @Severity(SeverityLevel.NORMAL)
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

    @Test @DisplayName("UC-09 А1: отсутствующее тело запроса")
    @Story("Накопительные цели")
    @Severity(SeverityLevel.NORMAL)
    void nullCreateBody() {
        GoalService.ValidationException exception = assertThrows(
                GoalService.ValidationException.class,
                () -> service.create(UUID.randomUUID(), null)
        );
        assertTrue(fields(exception).contains("body"));
    }

    @Test @DisplayName("UC-16 А1: отсутствующее тело или сумма пополнения")
    @Story("Накопительные цели")
    @Severity(SeverityLevel.NORMAL)
    void nullContributionBodyOrAmount() {
        GoalService.ValidationException noBody = assertThrows(
                GoalService.ValidationException.class,
                () -> service.contribute(
                        UUID.randomUUID(), UUID.randomUUID(), "key", null
                )
        );
        assertTrue(fields(noBody).contains("body"));

        GoalService.ValidationException noAmount = assertThrows(
                GoalService.ValidationException.class,
                () -> service.contribute(
                        UUID.randomUUID(), UUID.randomUUID(), "key",
                        new ContributionRequest(null, null)
                )
        );
        assertTrue(fields(noAmount).contains("amount"));
    }

    @Test @DisplayName("Сбой криптопровайдера SHA-256 преобразуется в IllegalStateException")
    @Story("Накопительные цели")
    @Severity(SeverityLevel.NORMAL)
    void wrapsHashFailure() {
        try (var digest = mockStatic(MessageDigest.class)) {
            digest.when(() -> MessageDigest.getInstance("SHA-256"))
                    .thenThrow(new NoSuchAlgorithmException("unavailable"));

            assertThrows(
                    IllegalStateException.class,
                    () -> service.contribute(
                            UUID.randomUUID(),
                            UUID.randomUUID(),
                            "key",
                            new ContributionRequest(BigDecimal.ONE, null)
                    )
            );
        }
    }

    @Test @DisplayName("Ошибка сериализации JSON преобразуется в IllegalStateException")
    @Story("Накопительные цели")
    @Severity(SeverityLevel.NORMAL)
    void wrapsJsonSerializationFailure() {
        Map<String, Object> selfReferencing = new HashMap<>();
        selfReferencing.put("self", selfReferencing);

        IllegalStateException exception = assertThrows(
                IllegalStateException.class,
                () -> service.writeJson(selfReferencing)
        );

        assertNotNull(exception.getCause());
    }
}
