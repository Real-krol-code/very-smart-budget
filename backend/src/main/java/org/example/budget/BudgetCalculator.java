package org.example.budget;

import org.example.budget.BudgetDtos.Allocation;
import org.example.budget.BudgetDtos.Problem;
import org.example.budget.BudgetDtos.Share;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public final class BudgetCalculator {

    private static final BigInteger TOTAL = BigInteger.valueOf(10000);

    private BudgetCalculator() {
    }

    public static List<Allocation> calculate(long income, List<Share> shares) {
        if (income <= 0 || shares == null || shares.isEmpty()) {
            throw new Problem(
                    400,
                    "allocations",
                    "INVALID_REQUEST",
                    "Нужны положительный доход и распределение"
            );
        }

        Set<UUID> ids = new HashSet<>();
        long total = 0;

        for (Share share : shares) {
            if (share == null
                    || share.categoryId() == null
                    || share.shareBasisPoints() < 0
                    || share.shareBasisPoints() > 10000) {
                throw new Problem(
                        400,
                        "allocations",
                        "INVALID_SHARE",
                        "Доля должна быть целым числом от 0 до 10000"
                );
            }

            if (!ids.add(share.categoryId())) {
                throw new Problem(
                        422,
                        "allocations",
                        "DUPLICATE_CATEGORY",
                        "Категория указана несколько раз"
                );
            }

            total += share.shareBasisPoints();
        }

        if (total != 10000) {
            throw new Problem(
                    422,
                    "allocations",
                    "SHARES_TOTAL_NOT_100_PERCENT",
                    "Сумма долей должна быть равна 10000"
            );
        }

        List<Part> parts = new ArrayList<>();
        long allocated = 0;

        for (Share share : shares) {
            BigInteger[] result = BigInteger.valueOf(income)
                    .multiply(BigInteger.valueOf(share.shareBasisPoints()))
                    .divideAndRemainder(TOTAL);

            long amount = result[0].longValueExact();
            allocated += amount;

            parts.add(new Part(
                    share,
                    amount,
                    result[1].intValueExact()
            ));
        }

        parts.sort(
                Comparator.comparingInt(Part::remainder)
                        .reversed()
                        .thenComparing(part -> part.share().categoryId().toString())
        );

        long remaining = income - allocated;
        List<Allocation> result = new ArrayList<>();

        for (int i = 0; i < parts.size(); i++) {
            Part part = parts.get(i);

            result.add(new Allocation(
                    part.share().categoryId(),
                    part.share().shareBasisPoints(),
                    part.amount() + (i < remaining ? 1 : 0)
            ));
        }

        result.sort(
                Comparator.comparing(value -> value.categoryId().toString())
        );

        return List.copyOf(result);
    }

    private record Part(Share share, long amount, int remainder) {
    }
}