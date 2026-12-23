package org.example.transaction;

import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

final class TransactionQueryBuilder {
    record Query(String sql, Map<String, Object> params) {}

    private TransactionQueryBuilder() {}

    static Query list(String select, UUID userId, OffsetDateTime from, OffsetDateTime to,
                      UUID categoryId, String type, OffsetDateTime cursorTime, UUID cursorId, int limit) {
        StringBuilder sql = new StringBuilder(select).append("""
                 WHERE t.user_id = :user
                   AND t.occurred_at >= :from
                   AND t.occurred_at < :to
                """);
        Map<String, Object> params = new HashMap<>();
        params.put("user", userId);
        params.put("from", from);
        params.put("to", to);
        params.put("limit", limit);

        if (categoryId != null) {
            sql.append(" AND t.category_id = :category");
            params.put("category", categoryId);
        }
        if (type != null) {
            sql.append(" AND t.transaction_type = :type");
            params.put("type", type);
        }
        if (cursorTime != null) {
            sql.append(" AND (t.occurred_at, t.id) < (:cursorTime, :cursorId)");
            params.put("cursorTime", cursorTime);
            params.put("cursorId", cursorId);
        }

        sql.append(" ORDER BY t.occurred_at DESC, t.id DESC LIMIT :limit");
        return new Query(sql.toString(), params);
    }
}
