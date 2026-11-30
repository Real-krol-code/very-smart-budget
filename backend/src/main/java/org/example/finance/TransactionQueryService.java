package org.example.finance;

import org.example.finance.TransactionDtos.TransactionPage;
import org.example.finance.TransactionDtos.TransactionView;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

@Service
public class TransactionQueryService {

    private static final String SELECT = """
            SELECT t.id, t.occurred_at, t.amount, t.currency_code, t.transaction_type,
                   t.transaction_status, t.merchant_name, t.mcc, t.description,
                   t.category_id, c.name AS category_name, t.transaction_source,
                   t.classification_method, t.imported_at
            FROM transactions t
            LEFT JOIN categories c ON c.id = t.category_id
            """;

    private final JdbcClient jdbc;

    public TransactionQueryService(JdbcClient jdbc) { this.jdbc = jdbc; }

    /** Список за месяц с курсорной пагинацией (сортировка occurred_at DESC, id DESC). */
    public TransactionPage list(UUID userId, YearMonth month, String cursor, int limit,
                                UUID categoryId, String type) {
        var from = month.atDay(1).atStartOfDay().toInstant(ZoneOffset.UTC);
        var to = month.plusMonths(1).atDay(1).atStartOfDay().toInstant(ZoneOffset.UTC);

        StringBuilder sql = new StringBuilder(SELECT)
                .append(" WHERE t.user_id = :user AND t.occurred_at >= :from AND t.occurred_at < :to ");
        if (categoryId != null) sql.append(" AND t.category_id = :cat ");
        if (type != null) sql.append(" AND t.transaction_type = :type ");

        OffsetDateTime cTs = null; UUID cId = null;
        if (cursor != null) {
            String[] p = decode(cursor).split("\\|", 2);
            try { cTs = OffsetDateTime.parse(p[0]); cId = UUID.fromString(p[1]); }
            catch (RuntimeException e) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "invalid cursor");
            }
            sql.append(" AND (t.occurred_at, t.id) < (:cTs, :cId) ");
        }
        sql.append(" ORDER BY t.occurred_at DESC, t.id DESC LIMIT :lim ");

        var spec = jdbc.sql(sql.toString())
                .param("user", userId)
                .param("from", OffsetDateTime.ofInstant(from, ZoneOffset.UTC))
                .param("to", OffsetDateTime.ofInstant(to, ZoneOffset.UTC))
                .param("lim", limit + 1);
        if (categoryId != null) spec = spec.param("cat", categoryId);
        if (type != null) spec = spec.param("type", type);
        if (cTs != null) spec = spec.param("cTs", cTs).param("cId", cId);

        List<TransactionView> rows = spec.query((rs, n) -> new TransactionView(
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
                rs.getObject("imported_at", OffsetDateTime.class))).list();

        boolean hasMore = rows.size() > limit;
        var items = hasMore ? rows.subList(0, limit) : rows;
        String next = hasMore ? encode(items.get(items.size() - 1)) : null;
        return new TransactionPage(items, next, limit);
    }

    public TransactionView get(UUID userId, UUID transactionId) {
        return jdbc.sql(SELECT + " WHERE t.id = :id AND t.user_id = :user ")
                .param("id", transactionId).param("user", userId)
                .query((rs, n) -> new TransactionView(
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
                        rs.getObject("imported_at", OffsetDateTime.class)))
                .optional()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "transaction not found"));
    }

    /** Назначить категорию + запись в историю. */
    @Transactional
    public TransactionView assignCategory(UUID userId, UUID transactionId, UUID categoryId, String reason) {
        var tx = get(userId, transactionId);

        // категория должна быть системной или своей
        boolean ok = jdbc.sql("""
                SELECT 1 FROM categories
                WHERE id = :cat AND is_active AND (user_id IS NULL OR user_id = :user)
                """).param("cat", categoryId).param("user", userId).query(Integer.class).optional().isPresent();
        if (!ok) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "category not available");

        jdbc.sql("""
                UPDATE transactions SET category_id = :cat, classification_method = 'MANUAL',
                       updated_at = CURRENT_TIMESTAMP
                WHERE id = :id AND user_id = :user AND occurred_at = :ts
                """)
                .param("cat", categoryId).param("id", transactionId)
                .param("user", userId).param("ts", tx.occurredAt()).update();

        jdbc.sql("""
                INSERT INTO transaction_category_history
                    (transaction_id, transaction_occurred_at, user_id,
                     previous_category_id, new_category_id, changed_by_user_id, change_reason)
                VALUES (:id, :ts, :user, :prev, :new, :user, :reason)
                """)
                .param("id", transactionId).param("ts", tx.occurredAt()).param("user", userId)
                .param("prev", tx.categoryId()).param("new", categoryId).param("reason", reason)
                .update();

        return get(userId, transactionId);
    }

    private String encode(TransactionView t) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(
                (t.occurredAt() + "|" + t.id()).getBytes(StandardCharsets.UTF_8));
    }
    private String decode(String s) {
        try { return new String(Base64.getUrlDecoder().decode(s), StandardCharsets.UTF_8); }
        catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "invalid cursor");
        }
    }
}
