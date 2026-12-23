package org.example.finance;

import org.example.finance.TransactionDtos.TransactionView;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class TransactionRepository {
    private static final String SELECT = """
            SELECT t.id, t.occurred_at, t.amount, t.currency_code,
                   t.transaction_type, t.transaction_status,
                   t.merchant_name, t.mcc, t.description,
                   t.category_id, c.name AS category_name,
                   t.transaction_source, t.classification_method,
                   t.imported_at, t.version
            FROM transactions t
            LEFT JOIN categories c ON c.id = t.category_id
            """;

    private static final RowMapper<TransactionView> MAPPER = (rs, rowNum) ->
            new TransactionView(
                    rs.getObject("id", UUID.class),
                    rs.getObject("occurred_at", OffsetDateTime.class),
                    rs.getBigDecimal("amount"),
                    rs.getString("currency_code"),
                    rs.getString("transaction_type"),
                    rs.getString("transaction_status"),
                    rs.getString("merchant_name"),
                    rs.getString("mcc"),
                    rs.getString("description"),
                    rs.getObject("category_id", UUID.class),
                    rs.getString("category_name"),
                    rs.getString("transaction_source"),
                    rs.getString("classification_method"),
                    rs.getObject("imported_at", OffsetDateTime.class),
                    rs.getLong("version")
            );

    private final JdbcClient jdbc;

    public TransactionRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    List<TransactionView> list(UUID userId, OffsetDateTime from, OffsetDateTime to, UUID categoryId,
                               String type, OffsetDateTime cursorTime, UUID cursorId, int limit) {
        StringBuilder sql = new StringBuilder(SELECT)
                .append("""
                         WHERE t.user_id = :user
                           AND t.occurred_at >= :from
                           AND t.occurred_at < :to
                        """);

        if (categoryId != null) {
            sql.append(" AND t.category_id = :category ");
        }

        if (type != null) {
            sql.append(" AND t.transaction_type = :type ");
        }

        if (cursorTime != null) {
            sql.append("""
                     AND (t.occurred_at, t.id) < (:cursorTime, :cursorId)
                    """);
        }

        sql.append(" ORDER BY t.occurred_at DESC, t.id DESC LIMIT :limit ");

        var query = jdbc.sql(sql.toString())
                .param("user", userId)
                .param("from", from)
                .param("to", to)
                .param("limit", limit);

        if (categoryId != null) {
            query = query.param("category", categoryId);
        }

        if (type != null) {
            query = query.param("type", type);
        }

        if (cursorTime != null) {
            query = query.param("cursorTime", cursorTime)
                    .param("cursorId", cursorId);
        }

        return query.query(MAPPER).list();
    }

    Optional<TransactionView> find(UUID user, UUID id, boolean lock) {
        String sql = SELECT + " WHERE t.id = :id AND t.user_id = :user";
        return jdbc.sql(lock ? sql + " FOR UPDATE OF t" : sql)
                .param("id", id).param("user", user)
                .query(MAPPER).optional();
    }

    List<TransactionView> topExpenses(UUID user, OffsetDateTime from, OffsetDateTime to, int limit) {
        return jdbc.sql(SELECT + """
                        WHERE t.user_id = :user AND t.occurred_at >= :start AND t.occurred_at < :end
                          AND t.transaction_type = 'EXPENSE' AND t.transaction_status = 'POSTED'
                          AND t.currency_code = 'RUB'
                        ORDER BY t.amount DESC, t.occurred_at DESC, t.id DESC
                        LIMIT :limit
                        """)
                .param("user", user).param("start", from)
                .param("end", to)
                .param("limit", limit).query(MAPPER).list();
    }

    void insertManual(UUID user, UUID id, OffsetDateTime date, CreateTransactionRequest request) {
        jdbc.sql("""
                INSERT INTO transactions (id, user_id, category_id, amount, currency_code,
                    transaction_type, description, occurred_at, transaction_source, classification_method)
                VALUES (:id, :user, :category, :amount, 'RUB', :type, :description, :date,
                    'MANUAL', :classification)
                """)
                .param("id", id).param("user", user)
                .param("category", request.categoryId())
                .param("amount", BigDecimal.valueOf(request.amountMinor(), 2))
                .param("type", request.type().name()).param("description", request.description().strip())
                .param("date", date).param("classification", request.categoryId() == null ? "NONE" : "MANUAL")
                .update();
    }

    void changeCategory(UUID user, UUID transaction, UUID category, long version) {
        jdbc.sql("""
                SELECT id FROM change_transaction_category(:user, :transaction, :category, :version)
                """).param("user", user).param("transaction", transaction)
                .param("category", category).param("version", version)
                .query(UUID.class).single();
    }

    boolean classify(UUID user, TransactionView current, UUID categoryId, UUID ruleId) {
        return jdbc.sql("""
                UPDATE transactions SET category_id = :category, classification_rule_id = :rule,
                    classification_method = 'RULE', version = version + 1,
                    updated_at = CURRENT_TIMESTAMP
                WHERE id = :id AND user_id = :user AND occurred_at = :time
                  AND version = :version AND category_id IS NULL AND classification_method = 'NONE'
                """).param("category", categoryId).param("rule", ruleId)
                .param("id", current.id()).param("user", user).param("time", current.occurredAt())
                .param("version", current.version()).update() == 1;
    }
}
