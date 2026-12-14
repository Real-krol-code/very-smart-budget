package org.example.finance;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public final class GoalDtos {
    private GoalDtos() {}

    public record CreateGoalRequest(String name, String description, BigDecimal targetAmount,
                                    String currency, LocalDate targetDate) {}

    public record ContributionRequest(BigDecimal amount, String note) {}

    public record GoalView(UUID id, String name, String description,
                           BigDecimal targetAmount, String currency, LocalDate targetDate,
                           String status, OffsetDateTime createdAt,
                           BigDecimal savedAmount, BigDecimal remainingAmount,
                           BigDecimal progressPercent, Long daysLeft, Integer monthsLeft,
                           BigDecimal recommendedMonthlyContribution,
                           boolean achieved, boolean overdue) {}

    public record ContributionView(UUID id, BigDecimal amount, String note, OffsetDateTime contributedAt) {}

    public record ContributionResponse(ContributionView contribution, GoalView goal) {}

    public record ContributionOutcome(ContributionResponse response, boolean replayed) {}

    public record GoalPage(List<GoalView> items, String nextCursor) {}

    public record FieldError(String field, String message) {}

    public record ValidationErrors(List<FieldError> errors) {}
}
