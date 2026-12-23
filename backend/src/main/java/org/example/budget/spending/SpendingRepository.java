package org.example.budget.spending;

import org.example.budget.domain.Category;
import org.example.budget.spending.BudgetLimitService.Usage;
import org.example.budget.spending.SpendingService.Snapshot;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Repository
public class SpendingRepository {
    private final JdbcClient jdbc;

    public SpendingRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public void lockMonth(UUID user, YearMonth month) {
        jdbc.sql("SELECT pg_advisory_xact_lock(hashtextextended(CAST(:key AS text), 0))")
                .param("key", "budget:" + user + ":" + month)
                .query((rs, row) -> 1).single();
    }

    public Map<UUID, Snapshot> read(UUID user, YearMonth month, Set<UUID> categoryIds,
                                    OffsetDateTime from, OffsetDateTime to) {
        if (categoryIds != null && categoryIds.isEmpty()) {
            return Map.of();
        }

        String filter = categoryIds == null ? "" : " AND category_id IN (:ids)";
        String sql = """
                WITH expenses AS (
                    SELECT category_id, SUM(amount) AS spent
                    FROM transactions
                    WHERE user_id = :user AND occurred_at >= :start AND occurred_at < :end
                      AND transaction_type = 'EXPENSE' AND transaction_status = 'POSTED'
                      AND currency_code = 'RUB' AND category_id IS NOT NULL
                      %s
                    GROUP BY category_id
                ), allocations AS (
                    SELECT a.category_id, a.allocation_amount
                    FROM budget_category_allocations a
                    JOIN budgets b ON b.id = a.budget_id
                    WHERE b.user_id = :user AND b.period_start = :month
                      %s
                )
                SELECT c.id, c.name, COALESCE(e.spent, 0) AS spent, a.allocation_amount
                FROM categories c
                LEFT JOIN expenses e ON e.category_id = c.id
                LEFT JOIN allocations a ON a.category_id = c.id
                WHERE (c.is_system OR c.user_id = :user) AND %s
                ORDER BY c.id
                """.formatted(filter, filter, categoryIds == null
                ? "(e.category_id IS NOT NULL OR a.category_id IS NOT NULL)"
                : "c.id IN (:ids)");

        var query = jdbc.sql(sql).param("user", user)
                .param("month", month.atDay(1))
                .param("start", from).param("end", to);
        if (categoryIds != null) {
            query = query.param("ids", categoryIds);
        }

        Map<UUID, Snapshot> result = new LinkedHashMap<>();
        query.query((rs, row) -> new Snapshot(
                new Category(rs.getObject("id", UUID.class), rs.getString("name")),
                new Usage(rs.getBigDecimal("spent"), rs.getBigDecimal("allocation_amount"))
        )).list().forEach(item -> result.put(item.category().id(), item));
        return result;
    }

    BigDecimal uncategorized(UUID user, OffsetDateTime from, OffsetDateTime to) {
        return jdbc.sql("""
                SELECT COALESCE(SUM(amount), 0) FROM transactions
                WHERE user_id = :user AND occurred_at >= :start AND occurred_at < :end
                  AND transaction_type = 'EXPENSE' AND transaction_status = 'POSTED'
                  AND currency_code = 'RUB' AND category_id IS NULL
                """).param("user", user).param("start", from)
                .param("end", to)
                .query(BigDecimal.class).single();
    }
}
