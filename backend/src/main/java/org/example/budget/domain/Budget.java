package org.example.budget.domain;

import java.util.List;
import java.util.UUID;

public record Budget(
        UUID id,
        String month,
        long version,
        String currency,
        long plannedIncomeMinor,
        List<Allocation> allocations
) {
}
