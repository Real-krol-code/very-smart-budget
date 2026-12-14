package org.example.budget;

import org.example.budget.BudgetLimitService.Usage;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class BudgetLimitServiceTest {

    private static Usage u(String spent, String limit) {
        return new Usage(new BigDecimal(spent), limit == null ? null : new BigDecimal(limit));
    }

    @Test @DisplayName("Ниже 80% — события нет (А1)")
    void below() { assertNull(BudgetLimitService.crossed(u("0", "1000"), u("500", "1000"))); }

    @Test @DisplayName("Пересечение 80% -> 80")
    void cross80() { assertEquals(80, BudgetLimitService.crossed(u("700", "1000"), u("850", "1000"))); }

    @Test @DisplayName("Пересечение 100% -> 100")
    void cross100() { assertEquals(100, BudgetLimitService.crossed(u("900", "1000"), u("1100", "1000"))); }

    @Test @DisplayName("Оба порога сразу -> старший 100 (А3)")
    void both() { assertEquals(100, BudgetLimitService.crossed(u("500", "1000"), u("1200", "1000"))); }

    @Test @DisplayName("Уже выше 80%, не пересекаем 100 -> null (А2, не дублируем)")
    void alreadyAbove80() { assertNull(BudgetLimitService.crossed(u("850", "1000"), u("900", "1000"))); }

    @Test @DisplayName("Уже выше 100% -> null")
    void alreadyAbove100() { assertNull(BudgetLimitService.crossed(u("1100", "1000"), u("1200", "1000"))); }

    @Test @DisplayName("Нет лимита -> null")
    void noLimit() { assertNull(BudgetLimitService.crossed(u("0", "1000"), u("500", null))); }

    @Test @DisplayName("Лимит появился и сразу >=80% -> 80")
    void limitAppeared() { assertEquals(80, BudgetLimitService.crossed(u("500", null), u("850", "1000"))); }
}
