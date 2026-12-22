package org.example.notification;

import org.example.budget.spending.BudgetLimitService.Change;
import org.example.budget.domain.Category;
import org.example.budget.spending.SpendingService;
import org.example.common.api.EventCursor;
import org.example.notification.Notification.Summary;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class NotificationRepository {
    private final JdbcClient jdbc;

    public NotificationRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void saveAndEnqueue(Change change, int threshold, String message) {
        UUID id = UUID.randomUUID();
        int inserted = jdbc.sql("""
                INSERT INTO notifications (id, user_id, notification_type, title, message, category_id,
                                           period_month, threshold, spent_amount, limit_amount)
                VALUES (:id, :user, :type, 'Лимит расходов', :message, :category,
                        :month, :threshold, :spent, :limit)
                ON CONFLICT (user_id, category_id, period_month, threshold) DO NOTHING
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
            jdbc.sql("INSERT INTO notification_outbox (notification_id) VALUES (:id)")
                    .param("id", id).update();
        }
    }

    List<Summary> page(UUID user, EventCursor.Position position, int limit) {
        String sql = "SELECT id, notification_type, message, created_at FROM notifications WHERE user_id = :user";
        if (position != null) {
            sql += " AND (created_at, id) < (:time, :id)";
        }
        var query = jdbc.sql(sql + " ORDER BY created_at DESC, id DESC LIMIT :count")
                .param("user", user).param("count", limit);
        if (position != null) {
            query = query.param("time", position.time()).param("id", position.id());
        }
        return query.query((rs, row) -> new Summary(rs.getObject("id", UUID.class),
                rs.getString("notification_type"), rs.getString("message"),
                rs.getObject("created_at", OffsetDateTime.class))).list();
    }

    Optional<Notification> find(UUID user, UUID notificationId) {
        return jdbc.sql("""
                SELECT n.*, n.category_snapshot ->> 'name' AS category_name,
                       CASE WHEN c.id IS NOT NULL THEN '/v1/budgets/' || b.id END AS url
                FROM notifications n
                LEFT JOIN budgets b ON b.user_id = n.user_id AND b.period_start = n.period_month
                LEFT JOIN budget_category_allocations a ON a.budget_id = b.id AND a.category_id = n.category_id
                LEFT JOIN categories c ON c.id = a.category_id AND c.is_active AND (c.is_system OR c.user_id = n.user_id)
                WHERE n.id = :id AND n.user_id = :user
                """).param("id", notificationId).param("user", user)
                .query((rs, row) -> new Notification(rs.getObject("id", UUID.class),
                        rs.getString("notification_type"), rs.getString("message"),
                        rs.getObject("created_at", OffsetDateTime.class),
                        YearMonth.from(rs.getObject("period_month", LocalDate.class)).toString(),
                        new Category(rs.getObject("category_id", UUID.class), rs.getString("category_name")),
                        SpendingService.minor(rs.getBigDecimal("spent_amount")),
                        SpendingService.minor(rs.getBigDecimal("limit_amount")), "RUB", rs.getString("url")))
                .optional();
    }
}
