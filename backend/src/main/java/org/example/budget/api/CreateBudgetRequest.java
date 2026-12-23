package org.example.budget.api;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import org.example.budget.domain.Share;

import java.util.List;

public record CreateBudgetRequest(
        @NotNull @Pattern(regexp = "(?!0000)[0-9]{4}-(0[1-9]|1[0-2])") String month,
        @NotNull @Positive Long plannedIncomeMinor,
        @NotEmpty List<@NotNull @Valid Share> allocations
) {
}
