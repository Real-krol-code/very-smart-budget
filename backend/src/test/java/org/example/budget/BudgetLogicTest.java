package org.example.budget;

import org.example.common.api.ApiException;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class BudgetLogicTest {

    private static final UUID A =
            UUID.fromString("00000000-0000-0000-0000-000000000001");

    private static final UUID B =
            UUID.fromString("00000000-0000-0000-0000-000000000002");

    private static final UUID C =
            UUID.fromString("00000000-0000-0000-0000-000000000003");

    @Test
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
