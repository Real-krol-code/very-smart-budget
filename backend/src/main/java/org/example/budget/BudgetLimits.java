package org.example.budget;

import org.example.budget.BudgetDtos.Category;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.UUID;

@Service
public class BudgetLimits {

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

    private final JdbcClient jdbc;

    public BudgetLimits(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void evaluate(Change change) {
        jdbc.sql("""
                        SELECT pg_advisory_xact_lock(
                            hashtextextended(CAST(:key AS TEXT), 0)
                        )
                        """)
                .param(
                        "key",
                        "limit:"
                                + change.userId()
                                + ":"
                                + change.month()
                                + ":"
                                + change.category().id()
                )
                .query((rs, row) -> 1)
                .list();

        Integer threshold = crossed(
                change.before(),
                change.after()
        );

        if (threshold == null) {
            return;
        }

        UUID id = UUID.randomUUID();

        String message = "Расходы по категории «"
                + change.category().name()
                + "» достигли "
                + threshold
                + "% лимита";

        int inserted = jdbc.sql("""
                        INSERT INTO notifications (
                            id,
                            user_id,
                            notification_type,
                            title,
                            message,
                            category_id,
                            category_snapshot,
                            period_month,
                            threshold,
                            spent_amount,
                            limit_amount
                        )
                        VALUES (
                            :id,
                            :user,
                            :type,
                            'Лимит расходов',
                            :message,
                            :category,
                            '{}'::JSONB,
                            :month,
                            :threshold,
                            :spent,
                            :limit
                        )
                        ON CONFLICT (
                            user_id,
                            category_id,
                            period_month,
                            threshold
                        ) DO NOTHING
                        """)
                .param("id", id)
                .param("user", change.userId())
                .param("type", "LIMIT_" + threshold)
                .param("message", message)
                .param("category", change.category().id())
                .param("month", change.month().atDay(1))
                .param("threshold", threshold)
                .param("spent", change.after().spentAmount())
                .param("limit", change.after().limitAmount())
                .update();

        if (inserted == 1) {
            jdbc.sql("""
                            INSERT INTO notification_outbox (notification_id)
                            VALUES (:id)
                            """)
                    .param("id", id)
                    .update();
        }
    }

    static Integer crossed(Usage before, Usage after) {
        if (after.limitAmount() == null
                || after.limitAmount().signum() <= 0) {
            return null;
        }

        for (int threshold : new int[]{100, 80}) {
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
                .multiply(BigDecimal.valueOf(100))
                .compareTo(
                        usage.limitAmount()
                                .multiply(BigDecimal.valueOf(threshold))
                );
    }
}