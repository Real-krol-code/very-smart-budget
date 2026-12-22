package org.example.history;

import org.example.budget.domain.Category;
import org.example.common.api.EventCursor;
import org.example.history.HistoryEvent.Initiator;
import org.example.history.HistoryEvent.Summary;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class HistoryRepository {
    private static final String TYPE = "TRANSACTION_CATEGORY_CHANGED";

    private final JdbcClient jdbc;

    public HistoryRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    boolean hasTransactionOrHistory(UUID user, UUID transactionId) {
        return jdbc.sql("""
                SELECT EXISTS(SELECT 1 FROM transaction_category_history
                              WHERE user_id = :user AND transaction_id = :id)
                    OR EXISTS(SELECT 1 FROM transactions WHERE user_id = :user AND id = :id)
                """).param("user", user).param("id", transactionId).query(Boolean.class).single();
    }

    List<Summary> page(UUID user, UUID transaction, EventCursor.Position position, int limit) {
        String sql = "SELECT id, changed_at FROM transaction_category_history WHERE user_id = :user";
        if (transaction != null) {
            sql += " AND transaction_id = :transaction";
        }
        if (position != null) {
            sql += " AND (changed_at, id) < (:time, :id)";
        }
        var query = jdbc.sql(sql + " ORDER BY changed_at DESC, id DESC LIMIT :count")
                .param("user", user).param("count", limit);
        if (transaction != null) {
            query = query.param("transaction", transaction);
        }
        if (position != null) {
            query = query.param("time", position.time()).param("id", position.id());
        }
        return query.query((rs, row) -> new Summary(rs.getObject("id", UUID.class),
                TYPE, rs.getObject("changed_at", OffsetDateTime.class))).list();
    }

    Optional<HistoryEvent> find(UUID user, UUID eventId) {
        return jdbc.sql("""
                SELECT h.id, h.changed_at, h.transaction_id, h.changed_by_user_id,
                       h.previous_category_snapshot ->> 'id' AS old_id,
                       h.previous_category_snapshot ->> 'name' AS old_name,
                       h.new_category_snapshot ->> 'id' AS new_id,
                       h.new_category_snapshot ->> 'name' AS new_name,
                       CASE WHEN t.id IS NOT NULL THEN '/v1/transactions/' || t.id END AS url
                FROM transaction_category_history h
                LEFT JOIN transactions t ON t.id = h.transaction_id AND t.user_id = h.user_id
                                         AND t.occurred_at = h.transaction_occurred_at
                WHERE h.id = :id AND h.user_id = :user
                """).param("id", eventId).param("user", user)
                .query((rs, row) -> new HistoryEvent(rs.getObject("id", UUID.class), TYPE,
                        rs.getObject("changed_at", OffsetDateTime.class),
                        rs.getObject("transaction_id", UUID.class), rs.getString("url"),
                        snapshot(rs, "old"), snapshot(rs, "new"),
                        new Initiator("USER", rs.getObject("changed_by_user_id", UUID.class))))
                .optional();
    }

    private static Category snapshot(ResultSet rs, String prefix) throws SQLException {
        String id = rs.getString(prefix + "_id");
        return id == null ? null : new Category(UUID.fromString(id), rs.getString(prefix + "_name"));
    }
}
