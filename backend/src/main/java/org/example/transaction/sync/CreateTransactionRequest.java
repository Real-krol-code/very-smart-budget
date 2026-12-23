package org.example.finance;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.util.UUID;

public record CreateTransactionRequest(
        @NotNull Type type,
        @NotNull @Positive @Max(9_007_199_254_740_991L) Long amountMinor,
        @NotNull LocalDate date,
        @NotBlank @Size(max = 255) String description,
        UUID categoryId
) {
    public enum Type { EXPENSE, INCOME }
}
