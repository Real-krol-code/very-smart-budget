package org.example.finance;

import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import io.qameta.allure.Story;
import org.example.finance.BankDtos.BankTransactionDto;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Epic("Банковские операции")
@Feature("Валидация импорта транзакций")
class TransactionValidatorTest {
    private final TransactionValidator validator = new TransactionValidator();
    private final YearMonth month = YearMonth.of(2026, 11);
    private final OffsetDateTime ts = OffsetDateTime.of(2026, 11, 10, 12, 0, 0, 0, ZoneOffset.UTC);

    private BankTransactionDto dto(BigDecimal amount, String currency, String type,
                                   OffsetDateTime occurredAt, String mcc) {
        return new BankTransactionDto("txn-1", amount, currency, type, "Shop", mcc, "d", occurredAt, "POSTED");
    }

    @Test
    @Story("Корректная операция")
    @DisplayName("Валидная банковская операция не содержит ошибок")
    @Severity(SeverityLevel.CRITICAL)
    void validRecordHasNoErrors() {
        assertTrue(validator.validate(dto(new BigDecimal("10.50"), "RUB", "EXPENSE", ts, "5411"), month).isEmpty());
    }

    @Test
    @Story("Некорректная операция")
    @DisplayName("Сумма, валюта, тип, MCC и дата проверяются")
    @Severity(SeverityLevel.CRITICAL)
    void rejectsBrokenFields() {
        assertFalse(validator.validate(dto(new BigDecimal("-1"), "RUB", "EXPENSE", ts, "5411"), month).isEmpty());
        assertFalse(validator.validate(dto(BigDecimal.TEN, "EURO", "EXPENSE", ts, "5411"), month).isEmpty());
        assertFalse(validator.validate(dto(BigDecimal.TEN, "RUB", "REFUND", ts, "5411"), month).isEmpty());
        assertFalse(validator.validate(dto(BigDecimal.TEN, "RUB", "EXPENSE", ts, "12A4"), month).isEmpty());
        assertFalse(validator.validate(dto(BigDecimal.TEN, "RUB", "EXPENSE", null, "5411"), month).isEmpty());
        assertFalse(validator.validate(dto(new BigDecimal("0.00001"), "RUB", "EXPENSE", ts, "5411"), month).isEmpty());
    }

    @Test
    @Story("Период импорта")
    @DisplayName("Операция вне запрошенного месяца отклоняется")
    @Severity(SeverityLevel.NORMAL)
    void rejectsRecordOutsideRequestedMonth() {
        assertFalse(validator.validate(dto(BigDecimal.TEN, "RUB", "EXPENSE", ts.minusMonths(1), "5411"), month).isEmpty());
    }
}
