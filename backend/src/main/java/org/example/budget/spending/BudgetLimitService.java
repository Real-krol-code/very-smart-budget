package org.example.budget.spending;

import org.example.budget.domain.Category;
import org.example.notification.NotificationRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.UUID;

@Service
public class BudgetLimitService {

    private static final int FULL_LIMIT = 100;
    private static final int WARNING_LEVEL = 80;

    public record Usage(
            BigDecimal spentAmount,
            BigDecimal limitAmount
    ) {
    }

    public record Change(
            UUID userId,
            YearMonth month,
            Category category,
            Usage before,
            Usage after
    ) {
    }

    private final NotificationRepository notifications;

    public BudgetLimitService(NotificationRepository notifications) {
        this.notifications = notifications;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void evaluate(Change change) {
        Integer threshold = crossed(
                change.before(),
                change.after()
        );

        if (threshold == null) {
            return;
        }

        String message = "Расходы по категории «"
                + change.category().name()
                + "» достигли "
                + threshold
                + "% лимита";

        notifications.saveAndEnqueue(change, threshold, message);
    }

    static Integer crossed(Usage before, Usage after) {
        if (after.limitAmount() == null
                || after.limitAmount().signum() <= 0) {
            return null;
        }

        for (int threshold : new int[]{FULL_LIMIT, WARNING_LEVEL}) {
            boolean previouslyBelow =
                    before.limitAmount() == null
                            || before.limitAmount().signum() <= 0
                            || compare(before, threshold) < 0;

            if (previouslyBelow && compare(after, threshold) >= 0) {
                return threshold;
            }
        }

        return null;
    }

    private static int compare(Usage usage, int threshold) {
        return usage.spentAmount()
                .multiply(BigDecimal.valueOf(FULL_LIMIT))
                .compareTo(
                        usage.limitAmount()
                                .multiply(BigDecimal.valueOf(threshold))
                );
    }
}
