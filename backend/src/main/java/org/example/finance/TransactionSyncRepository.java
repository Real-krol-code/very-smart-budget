package org.example.finance;

import org.example.finance.TransactionSyncService.SyncResult;
import org.example.finance.TransactionSyncService.SyncType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.time.YearMonth;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class TransactionSyncRepository {
    record Connection(UUID userId, String externalUserId) {}

    record ActiveConnection(UUID id, UUID userId, String externalUserId) {}

    private final JdbcClient jdbc;

    public TransactionSyncRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    List<ActiveConnection> activeConnections() {
        return jdbc.sql("""
                SELECT id, user_id, external_user_id FROM bank_connections
                WHERE provider_code = 'SAME_BANK' AND connection_status = 'ACTIVE'
                  AND external_user_id IS NOT NULL
                """).query((rs, row) -> new ActiveConnection(
                rs.getObject("id", UUID.class),
                rs.getObject("user_id", UUID.class),
                rs.getString("external_user_id"))).list();
    }

    List<UUID> activeConnectionIds() {
        return activeConnections().stream().map(ActiveConnection::id).toList();
    }

    Optional<Connection> activeConnection(UUID id, UUID owner) {
        String sql = """
                SELECT user_id, external_user_id FROM bank_connections
                WHERE id = :id AND provider_code = 'SAME_BANK'
                  AND connection_status = 'ACTIVE' AND external_user_id IS NOT NULL
                """;
        if (owner != null) {
            sql += " AND user_id = :user";
        }
        var query = jdbc.sql(sql).param("id", id);
        if (owner != null) {
            query = query.param("user", owner);
        }
        return query.query((rs, row) -> new Connection(rs.getObject("user_id", UUID.class),
                rs.getString("external_user_id"))).optional();
    }

    boolean start(UUID runId, UUID connectionId, UUID userId, YearMonth month, SyncType syncType) {
        return jdbc.sql("""
                        INSERT INTO transaction_sync_runs (
                            id,
                            bank_connection_id,
                            user_id,
                            period_month,
                            sync_type
                        )
                        VALUES (:id, :connection, :user, :month, :type)
                        ON CONFLICT (bank_connection_id, period_month)
                        WHERE sync_status = 'RUNNING'
                        DO NOTHING
                        """)
                .param("id", runId)
                .param("connection", connectionId)
                .param("user", userId)
                .param("month", month.atDay(1))
                .param("type", syncType.name())
                .update() == 1;
    }

    void finish(SyncResult result, int pages, String cursor, String errors) {
        jdbc.sql("""
                        UPDATE transaction_sync_runs
                        SET sync_status = :status,
                            finished_at = CURRENT_TIMESTAMP,
                            pages_fetched = :pages,
                            records_fetched = :fetched,
                            records_inserted = :inserted,
                            records_updated = 0,
                            records_unchanged = :unchanged,
                            records_changed_duplicates = :changedDuplicates,
                            records_invalid = :invalid,
                            records_failed = :failed,
                            classification_failed = :classificationFailed,
                            last_cursor = :cursor,
                            error_details = CAST(:errors AS JSONB)
                        WHERE id = :id
                        """)
                .param("status", result.status().name())
                .param("pages", pages)
                .param("fetched", result.fetched())
                .param("inserted", result.inserted())
                .param("unchanged", result.unchanged())
                .param("changedDuplicates", result.changedDuplicates())
                .param("invalid", result.invalid())
                .param("failed", result.failed())
                .param("classificationFailed", result.classificationFailed())
                .param("cursor", cursor)
                .param("errors", errors)
                .param("id", result.runId())
                .update();
    }

    void markSynced(UUID connectionId, UUID userId) {
        jdbc.sql("""
                        UPDATE bank_connections
                        SET last_synced_at = CURRENT_TIMESTAMP,
                            updated_at = CURRENT_TIMESTAMP
                        WHERE id = :id AND user_id = :user
                        """)
                .param("id", connectionId)
                .param("user", userId)
                .update();
    }
}