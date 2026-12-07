package org.example.finance;

import org.example.finance.TransactionDtos.TransactionPage;
import org.example.finance.TransactionDtos.TransactionView;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

@Service
public class TransactionQueryService {

    private static final Set<String> TYPES =
            Set.of("INCOME", "EXPENSE", "TRANSFER");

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

    public TransactionQueryService(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public TransactionPage list(
            UUID userId,
            YearMonth month,
            String cursor,
            int limit,
            UUID categoryId,
            String type
    ) {
        if (type != null && !TYPES.contains(type)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "invalid transaction type"
            );
        }

        OffsetDateTime from = month.atDay(1)
                .atStartOfDay()
                .atOffset(ZoneOffset.UTC);

        OffsetDateTime to = month.plusMonths(1)
                .atDay(1)
                .atStartOfDay()
                .atOffset(ZoneOffset.UTC);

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

        OffsetDateTime cursorTime = null;
        UUID cursorId = null;

        if (cursor != null) {
            try {
                String decoded = new String(
                        Base64.getUrlDecoder().decode(cursor),
                        StandardCharsets.UTF_8
                );

                String[] parts = decoded.split("\\|", 2);

                if (parts.length != 2) {
                    throw new IllegalArgumentException();
                }

                cursorTime = OffsetDateTime.parse(parts[0]);
                cursorId = UUID.fromString(parts[1]);
            } catch (RuntimeException exception) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "invalid cursor"
                );
            }

            sql.append("""
                     AND (t.occurred_at, t.id) < (:cursorTime, :cursorId)
                    """);
        }

        sql.append(" ORDER BY t.occurred_at DESC, t.id DESC LIMIT :limit ");

        var query = jdbc.sql(sql.toString())
                .param("user", userId)
                .param("from", from)
                .param("to", to)
                .param("limit", limit + 1);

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

        var rows = query.query(MAPPER).list();
        boolean hasMore = rows.size() > limit;
        var items = hasMore ? rows.subList(0, limit) : rows;

        String nextCursor = hasMore
                ? encode(items.get(items.size() - 1))
                : null;

        return new TransactionPage(items, nextCursor, limit);
    }

    public TransactionView get(UUID userId, UUID transactionId) {
        return jdbc.sql(
                        SELECT + " WHERE t.id = :id AND t.user_id = :user "
                )
                .param("id", transactionId)
                .param("user", userId)
                .query(MAPPER)
                .optional()
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "transaction not found"
                ));
    }

    @Transactional
    public TransactionView assignCategory(
            UUID userId,
            UUID transactionId,
            UUID categoryId,
            String reason,
            long version
    ) {
        TransactionView current = jdbc.sql(
                        SELECT + """
                                 WHERE t.id = :id AND t.user_id = :user
                                 FOR UPDATE OF t
                                """
                )
                .param("id", transactionId)
                .param("user", userId)
                .query(MAPPER)
                .optional()
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "transaction not found"
                ));

        if (current.version() != version) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "transaction version has changed"
            );
        }

        if (Objects.equals(current.categoryId(), categoryId)) {
            return current;
        }

        String previousSnapshot = jdbc.sql("""
                        SELECT category_snapshot(CAST(:category AS UUID))::TEXT
                        """)
                .param("category", current.categoryId())
                .query((rs, rowNum) -> rs.getString(1))
                .optional()
                .orElse(null);

        int changed = jdbc.sql("""
                        UPDATE transactions
                        SET category_id = :category,
                            classification_method = 'MANUAL',
                            classification_rule_id = NULL,
                            version = version + 1,
                            updated_at = CURRENT_TIMESTAMP
                        WHERE id = :id
                          AND user_id = :user
                          AND occurred_at = :occurredAt
                          AND version = :version
                        """)
                .param("category", categoryId)
                .param("id", transactionId)
                .param("user", userId)
                .param("occurredAt", current.occurredAt())
                .param("version", version)
                .update();

        if (changed != 1) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "transaction version has changed"
            );
        }

        jdbc.sql("""
                        INSERT INTO transaction_category_history (
                            transaction_id,
                            transaction_occurred_at,
                            user_id,
                            previous_category_id,
                            new_category_id,
                            changed_by_user_id,
                            change_reason,
                            previous_category_snapshot,
                            new_category_snapshot
                        )
                        VALUES (
                            :id,
                            :occurredAt,
                            :user,
                            :previousCategory,
                            :newCategory,
                            :user,
                            :reason,
                            CAST(:previousSnapshot AS JSONB),
                            category_snapshot(CAST(:newCategory AS UUID))
                        )
                        """)
                .param("id", transactionId)
                .param("occurredAt", current.occurredAt())
                .param("user", userId)
                .param("previousCategory", current.categoryId())
                .param("newCategory", categoryId)
                .param("reason", reason)
                .param("previousSnapshot", previousSnapshot)
                .update();

        return get(userId, transactionId);
    }

    private String encode(TransactionView transaction) {
        String value = transaction.occurredAt() + "|" + transaction.id();

        return Base64.getUrlEncoder()
                .withoutPadding()
                .encodeToString(value.getBytes(StandardCharsets.UTF_8));
    }
}