package org.example.budget;

import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import io.qameta.allure.Story;
import org.example.budget.BudgetDtos.Problem;
import org.example.budget.BudgetDtos.Share;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@Epic("Бюджетирование")
@Feature("Распределение и контроль лимитов")
class BudgetLogicTest {

    private static final UUID A =
            UUID.fromString("00000000-0000-0000-0000-000000000001");

    private static final UUID B =
            UUID.fromString("00000000-0000-0000-0000-000000000002");

    private static final UUID C =
            UUID.fromString("00000000-0000-0000-0000-000000000003");

    @Test
    @Story("Распределение суммы")
    @DisplayName("Неделимый остаток распределяется по дробной части долей")
    @Severity(SeverityLevel.CRITICAL)
    void distributesRemainderByFraction() {
        var result = BudgetCalculator.calculate(
                101,
                List.of(
                        new Share(A, 3333),
                        new Share(B, 3333),
                        new Share(C, 3334)
                )
        );

        assertEquals(
                List.of(34L, 33L, 34L),
                result.stream()
                        .map(BudgetDtos.Allocation::limitMinor)
                        .toList()
        );
    }

    @Test
    @Story("Распределение суммы")
    @DisplayName("Равные остатки разрешаются детерминированно по идентификатору категории")
    void resolvesEqualRemaindersByCategoryId() {
        var result = BudgetCalculator.calculate(
                1,
                List.of(
                        new Share(B, 5000),
                        new Share(A, 5000)
                )
        );

        assertEquals(1, result.get(0).limitMinor());
        assertEquals(0, result.get(1).limitMinor());
    }

    @Test
    @Story("Распределение суммы")
    @DisplayName("Категория с нулевой долей не получает сумму")
    void zeroShareReceivesNothing() {
        var result = BudgetCalculator.calculate(
                17,
                List.of(
                        new Share(A, 0),
                        new Share(B, 10000)
                )
        );

        assertEquals(0, result.get(0).limitMinor());
        assertEquals(17, result.get(1).limitMinor());
    }

    @Test
    @Story("Распределение суммы")
    @DisplayName("Максимальное значение Long распределяется без переполнения")
    @Severity(SeverityLevel.CRITICAL)
    void supportsMaximumLongWithoutOverflow() {
        var result = BudgetCalculator.calculate(
                Long.MAX_VALUE,
                List.of(
                        new Share(A, 3333),
                        new Share(B, 3333),
                        new Share(C, 3334)
                )
        );

        BigInteger total = result.stream()
                .map(value -> BigInteger.valueOf(value.limitMinor()))
                .reduce(BigInteger.ZERO, BigInteger::add);

        assertEquals(
                BigInteger.valueOf(Long.MAX_VALUE),
                total
        );
    }

    @Test
    @Story("Валидация распределения")
    @DisplayName("Неверная сумма долей и повтор категории отклоняются")
    @Severity(SeverityLevel.CRITICAL)
    void rejectsWrongTotalAndRepeatedCategories() {
        Problem total = assertThrows(
                Problem.class,
                () -> BudgetCalculator.calculate(
                        100,
                        List.of(new Share(A, 9000))
                )
        );

        assertEquals(
                "SHARES_TOTAL_NOT_100_PERCENT",
                total.reason
        );

        Problem duplicate = assertThrows(
                Problem.class,
                () -> BudgetCalculator.calculate(
                        100,
                        List.of(
                                new Share(A, 5000),
                                new Share(A, 5000)
                        )
                )
        );

        assertEquals(
                "DUPLICATE_CATEGORY",
                duplicate.reason
        );
    }

    @Test
    @Story("Контроль лимитов")
    @DisplayName("Порог 80% определяется без округления")
    @Severity(SeverityLevel.CRITICAL)
    void detectsThresholdWithoutRounding() {
        assertNull(BudgetLimits.crossed(
                usage("79.99", "100"),
                usage("79.9999", "100")
        ));

        assertEquals(
                Integer.valueOf(80),
                BudgetLimits.crossed(
                        usage("79.99", "100"),
                        usage("80", "100")
                )
        );
    }

    @Test
    @Story("Контроль лимитов")
    @DisplayName("При пересечении обоих порогов выбирается 100%")
    void prefersOneHundredWhenBothThresholdsAreCrossed() {
        assertEquals(
                Integer.valueOf(100),
                BudgetLimits.crossed(
                        usage("20", "100"),
                        usage("120", "100")
                )
        );

        assertEquals(
                Integer.valueOf(100),
                BudgetLimits.crossed(
                        usage("120", null),
                        usage("120", "100")
                )
        );
    }

    @Test
    @Story("Контроль лимитов")
    @DisplayName("Изменение и снятие лимита корректно влияет на порог")
    void handlesChangedAndRemovedLimits() {
        assertEquals(
                Integer.valueOf(80),
                BudgetLimits.crossed(
                        usage("90", "200"),
                        usage("90", "100")
                )
        );

        assertNull(BudgetLimits.crossed(
                usage("90", "100"),
                usage("90", "200")
        ));

        assertNull(BudgetLimits.crossed(
                usage("90", "100"),
                usage("90", "0")
        ));

        assertNull(BudgetLimits.crossed(
                usage("90", "100"),
                usage("90", null)
        ));
    }

    private static BudgetLimits.Usage usage(
            String spent,
            String limit
    ) {
        return new BudgetLimits.Usage(
                new BigDecimal(spent),
                limit == null ? null : new BigDecimal(limit)
        );
    }
}