package org.example.budget;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

import java.util.List;

public record UpdateBudgetRequest(
        @NotNull @Positive Long version,
        @NotNull @Positive Long plannedIncomeMinor,
        @NotEmpty List<@NotNull @Valid Share> allocations
) {
}
