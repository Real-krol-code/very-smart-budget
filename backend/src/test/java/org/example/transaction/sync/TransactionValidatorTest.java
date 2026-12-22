package org.example.transaction.sync;

import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import io.qameta.allure.Story;
import org.example.integration.bank.BankDtos.BankTransactionDto;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.YearMonth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Epic("Банковские операции")
@Feature("Валидация операций")
class TransactionValidatorTest {

    private final TransactionValidator validator = new TransactionValidator();
    private static final YearMonth MONTH = YearMonth.of(2026, 11);

    private static BankTransactionDto dto(String id, BigDecimal amount, String currency, String type,
                                          String merchant, String mcc, OffsetDateTime at, String status) {
        return new BankTransactionDto(id, amount, currency, type, merchant, mcc, "desc", at, status);
    }

    private static BankTransactionDto valid() {
        return dto("ext-1", new BigDecimal("100.50"), "RUB", "EXPENSE", "Shop", "5411",
                OffsetDateTime.parse("2026-11-15T10:00:00Z"), "POSTED");
    }

    @Test @DisplayName("Валидная запись — ошибок нет")
    @Story("Валидация операций")
    @Severity(SeverityLevel.CRITICAL)
    void validRecord() { assertTrue(validator.validate(valid(), MONTH).isEmpty()); }

    @Test @DisplayName("null-запись")
    @Story("Валидация операций")
    @Severity(SeverityLevel.NORMAL)
    void nullRecord() { assertEquals(1, validator.validate(null, MONTH).size()); }

    @Test @DisplayName("id: пустой/длиннее 255")
    @Story("Валидация операций")
    @Severity(SeverityLevel.NORMAL)
    void badId() {
        assertFalse(validator.validate(dto(" ", new BigDecimal("1"), "RUB", "EXPENSE", null, null,
                OffsetDateTime.parse("2026-11-15T10:00:00Z"), "POSTED"), MONTH).isEmpty());
        assertFalse(validator.validate(dto("x".repeat(256), new BigDecimal("1"), "RUB", "EXPENSE", null, null,
                OffsetDateTime.parse("2026-11-15T10:00:00Z"), "POSTED"), MONTH).isEmpty());
    }

    @Test @DisplayName("amount: null/ноль/отрицательный/scale>4/переполнение")
    @Story("Валидация операций")
    @Severity(SeverityLevel.NORMAL)
    void badAmount() {
        var at = OffsetDateTime.parse("2026-11-15T10:00:00Z");
        assertFalse(validator.validate(dto("1", null, "RUB", "EXPENSE", null, null, at, "POSTED"), MONTH).isEmpty());
        assertFalse(validator.validate(dto("1", BigDecimal.ZERO, "RUB", "EXPENSE", null, null, at, "POSTED"), MONTH).isEmpty());
        assertFalse(validator.validate(dto("1", new BigDecimal("-1"), "RUB", "EXPENSE", null, null, at, "POSTED"), MONTH).isEmpty());
        assertTrue(validator.validate(dto("1", new BigDecimal("1.00001"), "RUB", "EXPENSE", null, null, at, "POSTED"), MONTH)
                .stream().anyMatch(e -> e.contains("NUMERIC")));
        assertTrue(validator.validate(dto("1", new BigDecimal("1234567890123456"), "RUB", "EXPENSE", null, null, at, "POSTED"), MONTH)
                .stream().anyMatch(e -> e.contains("NUMERIC")));
    }

    @Test @DisplayName("Только RUB")
    @Story("Валидация операций")
    @Severity(SeverityLevel.CRITICAL)
    void currency() {
        assertTrue(validator.validate(dto("1", new BigDecimal("1"), "USD", "EXPENSE", null, null,
                        OffsetDateTime.parse("2026-11-15T10:00:00Z"), "POSTED"), MONTH)
                .stream().anyMatch(e -> e.contains("currency")));
    }

    @Test @DisplayName("type/status вне допустимых")
    @Story("Валидация операций")
    @Severity(SeverityLevel.CRITICAL)
    void enums() {
        var at = OffsetDateTime.parse("2026-11-15T10:00:00Z");
        assertTrue(validator.validate(dto("1", new BigDecimal("1"), "RUB", "REFUND", null, null, at, "POSTED"), MONTH)
                .stream().anyMatch(e -> e.contains("type")));
        assertTrue(validator.validate(dto("1", new BigDecimal("1"), "RUB", "EXPENSE", null, null, at, "UNKNOWN"), MONTH)
                .stream().anyMatch(e -> e.contains("status")));
    }

    @Test @DisplayName("Отсутствующие type/status отклоняются")
    @Story("Валидация операций")
    @Severity(SeverityLevel.NORMAL)
    void nullEnums() {
        var at = OffsetDateTime.parse("2026-11-15T10:00:00Z");
        var errors = validator.validate(dto("1", new BigDecimal("1"), "RUB", null, null, null, at, null), MONTH);
        assertTrue(errors.stream().anyMatch(e -> e.contains("type")));
        assertTrue(errors.stream().anyMatch(e -> e.contains("status")));
    }

    @Test @DisplayName("occurredAt: null/вне месяца/UTC-границы")
    @Story("Валидация операций")
    @Severity(SeverityLevel.CRITICAL)
    void occurredAt() {
        assertFalse(validator.validate(dto("1", new BigDecimal("1"), "RUB", "EXPENSE", null, null, null, "POSTED"), MONTH).isEmpty());
        assertTrue(validator.validate(dto("1", new BigDecimal("1"), "RUB", "EXPENSE", null, null,
                        OffsetDateTime.parse("2026-12-01T00:00:00Z"), "POSTED"), MONTH)
                .stream().anyMatch(e -> e.contains("outside")));
        // 1 декабря 00:30 +03:00 = 30 ноября 21:30 UTC — ещё ноябрь
        assertTrue(validator.validate(dto("1", new BigDecimal("1"), "RUB", "EXPENSE", null, null,
                OffsetDateTime.parse("2026-12-01T00:30:00+03:00"), "POSTED"), MONTH).isEmpty());
    }

    @Test @DisplayName("mcc: не 4 цифры; merchant длиннее 255")
    @Story("Валидация операций")
    @Severity(SeverityLevel.CRITICAL)
    void mccAndMerchant() {
        var at = OffsetDateTime.parse("2026-11-15T10:00:00Z");
        assertTrue(validator.validate(dto("1", new BigDecimal("1"), "RUB", "EXPENSE", null, "12a4", at, "POSTED"), MONTH)
                .stream().anyMatch(e -> e.contains("mcc")));
        assertTrue(validator.validate(dto("1", new BigDecimal("1"), "RUB", "EXPENSE", "x".repeat(256), null, at, "POSTED"), MONTH)
                .stream().anyMatch(e -> e.contains("merchantName")));
    }

    @Test @DisplayName("Несколько ошибок накапливаются")
    @Story("Валидация операций")
    @Severity(SeverityLevel.NORMAL)
    void multipleErrors() {
        assertTrue(validator.validate(dto(null, BigDecimal.ZERO, "EUR", "REFUND", null, "12", null, "X"), MONTH).size() >= 5);
    }
}
