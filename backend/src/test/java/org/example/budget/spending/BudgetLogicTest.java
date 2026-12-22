package org.example.budget.spending;

import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import io.qameta.allure.Story;
import org.example.budget.domain.Allocation;
import org.example.budget.domain.BudgetCalculator;
import org.example.budget.domain.Share;
import org.example.common.api.ApiException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@Epic("Бюджеты")
@Feature("Расчёт бюджета и порогов лимитов")
class BudgetLogicTest {

    private static final UUID A =
            UUID.fromString("00000000-0000-0000-0000-000000000001");

    private static final UUID B =
            UUID.fromString("00000000-0000-0000-0000-000000000002");

    private static final UUID C =
            UUID.fromString("00000000-0000-0000-0000-000000000003");

    @Test
    @Story("Распределение долей")
    @DisplayName("Остаток распределяется по наибольшей дробной части")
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
                        .map(Allocation::limitMinor)
                        .toList()
        );
    }

    @Test
    @Story("Распределение долей")
    @DisplayName("При равных остатках приоритет определяется categoryId")
    @Severity(SeverityLevel.NORMAL)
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
    @Story("Распределение долей")
    @DisplayName("Нулевая доля не получает сумму")
    @Severity(SeverityLevel.NORMAL)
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
    @Story("Граничные значения")
    @DisplayName("Максимальный Long распределяется без переполнения")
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
    @Story("Валидация долей")
    @DisplayName("Неполная сумма долей и повтор категории отклоняются")
    @Severity(SeverityLevel.CRITICAL)
    void rejectsWrongTotalAndRepeatedCategories() {
        ApiException total = assertThrows(
                ApiException.class,
                () -> BudgetCalculator.calculate(
                        100,
                        List.of(new Share(A, 9000))
                )
        );

        assertEquals(
                "SHARES_TOTAL_NOT_100_PERCENT",
                total.details().getFirst().reason()
        );

        ApiException duplicate = assertThrows(
                ApiException.class,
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
                duplicate.details().getFirst().reason()
        );
    }

    @Test
    @Story("Валидация входа")
    @DisplayName("Неположительный доход и отсутствующее распределение отклоняются")
    @Severity(SeverityLevel.NORMAL)
    void rejectsNonPositiveIncomeAndMissingShares() {
        for (long income : new long[]{0, -1}) {
            ApiException exception = assertThrows(
                    ApiException.class,
                    () -> BudgetCalculator.calculate(income, List.of(new Share(A, 10000)))
            );
            assertEquals("INVALID_REQUEST", exception.code());
        }

        ApiException noShares = assertThrows(
                ApiException.class,
                () -> BudgetCalculator.calculate(100, null)
        );
        assertEquals("INVALID_REQUEST", noShares.code());

        ApiException emptyShares = assertThrows(
                ApiException.class,
                () -> BudgetCalculator.calculate(100, List.of())
        );
        assertEquals("INVALID_REQUEST", emptyShares.code());
    }

    @Test
    @Story("Валидация долей")
    @DisplayName("Некорректная доля отклоняется по каждому из полей")
    @Severity(SeverityLevel.NORMAL)
    void rejectsInvalidShareFields() {
        List<Share> invalid = List.of(
                new Share(null, 10000),
                new Share(A, null),
                new Share(A, -1),
                new Share(A, 10001)
        );
        for (Share share : invalid) {
            ApiException exception = assertThrows(
                    ApiException.class,
                    () -> BudgetCalculator.calculate(100, List.of(share))
            );
            assertEquals("INVALID_SHARE", exception.details().getFirst().reason());
        }

        ApiException nullShare = assertThrows(
                ApiException.class,
                () -> BudgetCalculator.calculate(100, java.util.Arrays.asList((Share) null))
        );
        assertEquals("INVALID_SHARE", nullShare.details().getFirst().reason());
    }

    @Test
    @Story("Пороги лимита")
    @DisplayName("Порог 80% определяется без округления")
    @Severity(SeverityLevel.BLOCKER)
    void detectsThresholdWithoutRounding() {
        assertNull(BudgetLimitService.crossed(
                usage("79.99", "100"),
                usage("79.9999", "100")
        ));

        assertEquals(
                Integer.valueOf(80),
                BudgetLimitService.crossed(
                        usage("79.99", "100"),
                        usage("80", "100")
                )
        );
    }

    @Test
    @Story("Пороги лимита")
    @DisplayName("При пересечении обоих порогов выбирается 100%")
    @Severity(SeverityLevel.CRITICAL)
    void prefersOneHundredWhenBothThresholdsAreCrossed() {
        assertEquals(
                Integer.valueOf(100),
                BudgetLimitService.crossed(
                        usage("20", "100"),
                        usage("120", "100")
                )
        );

        assertEquals(
                Integer.valueOf(100),
                BudgetLimitService.crossed(
                        usage("120", null),
                        usage("120", "100")
                )
        );
    }

    @Test
    @Story("Пороги лимита")
    @DisplayName("Изменение и удаление лимита не дают ложного порога")
    @Severity(SeverityLevel.NORMAL)
    void handlesChangedAndRemovedLimits() {
        assertEquals(
                Integer.valueOf(80),
                BudgetLimitService.crossed(
                        usage("90", "200"),
                        usage("90", "100")
                )
        );

        assertNull(BudgetLimitService.crossed(
                usage("90", "100"),
                usage("90", "200")
        ));

        assertNull(BudgetLimitService.crossed(
                usage("90", "100"),
                usage("90", "0")
        ));

        assertNull(BudgetLimitService.crossed(
                usage("90", "100"),
                usage("90", null)
        ));
    }

    private static BudgetLimitService.Usage usage(
            String spent,
            String limit
    ) {
        return new BudgetLimitService.Usage(
                new BigDecimal(spent),
                limit == null ? null : new BigDecimal(limit)
        );
    }
}
