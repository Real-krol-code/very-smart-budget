package org.example.budget.domain;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import org.example.common.api.UuidDeserializer;
import tools.jackson.databind.annotation.JsonDeserialize;

import java.util.UUID;

public record Share(
        @NotNull @JsonDeserialize(using = UuidDeserializer.class) UUID categoryId,
        @NotNull @PositiveOrZero @Max(BudgetCalculator.FULL_SHARE) Integer shareBasisPoints
) {
}
