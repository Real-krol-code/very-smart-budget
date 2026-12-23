package org.example.finance;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

public final class GoalDtos {
    private GoalDtos() {}

    public record GoalCreate(String name, Long targetMinor, LocalDate deadline) {}

    public record GoalView(UUID id, String name, String currency,
                           long targetMinor, long savedMinor, long remainingMinor,
                           long progressBasisPoints, LocalDate deadline, long remainingMonths,
                           Long recommendedMonthlyMinor, String status) {}

    public record ContributionCreate(Long amountMinor) {}

    public record ContributionResult(UUID contributionId, long amountMinor,
                                     OffsetDateTime createdAt, GoalView goal) {}
}