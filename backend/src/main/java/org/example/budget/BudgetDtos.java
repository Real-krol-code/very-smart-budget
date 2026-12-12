package org.example.budget;

import java.util.List;
import java.util.UUID;

public final class BudgetDtos {

    private BudgetDtos() {
    }

    public record Category(UUID id, String name) {
    }

    public record Share(UUID categoryId, int shareBasisPoints) {
    }

    public record Allocation(
            UUID categoryId,
            int shareBasisPoints,
            long limitMinor
    ) {
    }

    public record Create(
            String month,
            long plannedIncomeMinor,
            List<Share> allocations
    ) {
    }

    public record Update(
            long version,
            long plannedIncomeMinor,
            List<Share> allocations
    ) {
    }

    public record Budget(
            UUID id,
            String month,
            long version,
            String currency,
            long plannedIncomeMinor,
            List<Allocation> allocations
    ) {
    }

    public static final class Problem extends RuntimeException {

        public final int status;
        public final String field;
        public final String reason;

        public Problem(
                int status,
                String field,
                String reason,
                String message
        ) {
            super(message);
            this.status = status;
            this.field = field;
            this.reason = reason;
        }
    }
}