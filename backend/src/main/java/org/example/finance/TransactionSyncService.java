package org.example.finance;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

@Service
public class TransactionSyncService {

    public record SyncResult(
            UUID runId,
            String status,
            int fetched,
            int inserted,
            int updated,
            int unchanged,
            int changedDuplicates,
            int invalid,
            int failed
    ) {
    }

    private record Connection(
            UUID userId,
            String externalAccountId
    ) {
    }

    private static final class Stats {
        int pages;
        int fetched;
        int inserted;
        int unchanged;
        int changedDuplicates;
        int invalid;
        int failed;
    }

    private final JdbcClient jdbc;
    private final SameBankClient client;
    private final TransactionValidator validator;
    private final TransactionImportService importer;
    private final JsonMapper json = JsonMapper.builder().build();

    public TransactionSyncService(
            JdbcClient jdbc,
            SameBankClient client,
            TransactionValidator validator,
            TransactionImportService importer
    ) {
        this.jdbc = jdbc;
        this.client = client;
        this.validator = validator;
        this.importer = importer;
    }

    public Optional<SyncResult> syncManual(
            UUID userId,
            UUID connectionId,
            YearMonth month
    ) {
        Connection connection = jdbc.sql("""
                        SELECT user_id, external_account_id
                        FROM bank_connections
                        WHERE id = :id
                          AND user_id = :user
                          AND provider_code = 'SAME_BANK'
                          AND connection_status = 'ACTIVE'
                        """)
                .param("id", connectionId)
                .param("user", userId)
                .query((rs, rowNum) -> new Connection(
                        rs.getObject("user_id", UUID.class),
                        rs.getString("external_account_id")
                ))
                .optional()
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "active bank connection not found"
                ));

        return run(connectionId, connection, month, "MANUAL");
    }

    public Optional<SyncResult> sync(
            UUID connectionId,
            YearMonth month,
            String syncType
    ) {
        if (!"SCHEDULED".equals(syncType)) {
            throw new IllegalArgumentException(
                    "Manual synchronization requires an authenticated user"
            );
        }

        Connection connection = jdbc.sql("""
                        SELECT user_id, external_account_id
                        FROM bank_connections
                        WHERE id = :id
                          AND provider_code = 'SAME_BANK'
                          AND connection_status = 'ACTIVE'
                        """)
                .param("id", connectionId)
                .query((rs, rowNum) -> new Connection(
                        rs.getObject("user_id", UUID.class),
                        rs.getString("external_account_id")
                ))
                .optional()
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "active bank connection not found"
                ));

        return run(connectionId, connection, month, "SCHEDULED");
    }

    private Optional<SyncResult> run(
            UUID connectionId,
            Connection connection,
            YearMonth month,
            String syncType
    ) {
        UUID runId = UUID.randomUUID();

        int started = jdbc.sql("""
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
                .param("user", connection.userId())
                .param("month", month.atDay(1))
                .param("type", syncType)
                .update();

        if (started == 0) {
            return Optional.empty();
        }

        Stats stats = new Stats();
        List<Map<String, Object>> errors = new ArrayList<>();
        Set<String> cursors = new HashSet<>();
        String cursor = null;
        boolean interrupted = false;

        try {
            while (true) {
                var page = client.fetchPage(
                        connection.externalAccountId(),
                        month,
                        cursor
                );

                stats.pages++;

                for (var operation : page.items()) {
                    stats.fetched++;

                    var problems = validator.validate(operation, month);

                    if (!problems.isEmpty()) {
                        stats.invalid++;
                        errors.add(Map.of(
                                "externalId", String.valueOf(operation.id()),
                                "problems", problems
                        ));
                        continue;
                    }

                    try {
                        var outcome = importer.importOne(
                                connection.userId(),
                                connectionId,
                                operation
                        );

                        switch (outcome) {
                            case INSERTED -> stats.inserted++;
                            case UNCHANGED -> stats.unchanged++;
                            case CHANGED_DUPLICATE -> stats.changedDuplicates++;
                        }
                    } catch (Exception exception) {
                        stats.failed++;
                        errors.add(Map.of(
                                "externalId", String.valueOf(operation.id()),
                                "error", String.valueOf(exception.getMessage())
                        ));
                    }
                }

                cursor = page.nextCursor();

                if (cursor == null) {
                    break;
                }

                if (!cursors.add(cursor)) {
                    throw new IllegalStateException(
                            "Bank returned a repeated page cursor"
                    );
                }
            }
        } catch (Exception exception) {
            interrupted = true;
            errors.add(Map.of(
                    "pageError", String.valueOf(exception.getMessage()),
                    "cursor", String.valueOf(cursor)
            ));
        }

        int processed = stats.inserted
                + stats.unchanged
                + stats.changedDuplicates;

        String resultStatus;

        if (!interrupted && stats.invalid == 0 && stats.failed == 0) {
            resultStatus = "SUCCESS";
        } else if (processed > 0) {
            resultStatus = "PARTIAL_SUCCESS";
        } else {
            resultStatus = "FAILED";
        }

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
                            last_cursor = :cursor,
                            error_details = CAST(:errors AS JSONB)
                        WHERE id = :id
                        """)
                .param("status", resultStatus)
                .param("pages", stats.pages)
                .param("fetched", stats.fetched)
                .param("inserted", stats.inserted)
                .param("unchanged", stats.unchanged)
                .param("changedDuplicates", stats.changedDuplicates)
                .param("invalid", stats.invalid)
                .param("failed", stats.failed)
                .param("cursor", cursor)
                .param("errors", json.writeValueAsString(errors))
                .param("id", runId)
                .update();

        if ("SUCCESS".equals(resultStatus)) {
            jdbc.sql("""
                            UPDATE bank_connections
                            SET last_synced_at = CURRENT_TIMESTAMP,
                                updated_at = CURRENT_TIMESTAMP
                            WHERE id = :id AND user_id = :user
                            """)
                    .param("id", connectionId)
                    .param("user", connection.userId())
                    .update();
        }

        return Optional.of(new SyncResult(
                runId,
                resultStatus,
                stats.fetched,
                stats.inserted,
                0,
                stats.unchanged,
                stats.changedDuplicates,
                stats.invalid,
                stats.failed
        ));
    }
}