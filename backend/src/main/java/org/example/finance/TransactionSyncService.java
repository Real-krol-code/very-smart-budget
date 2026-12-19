package org.example.finance;

import org.example.finance.TransactionSyncRepository.Connection;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

@Service
public class TransactionSyncService {

    public enum SyncStatus { SUCCESS, PARTIAL_SUCCESS, FAILED }
    enum SyncType { MANUAL, SCHEDULED }

    public record SyncResult(
            UUID runId,
            SyncStatus status,
            int fetched,
            int inserted,
            int updated,
            int unchanged,
            int changedDuplicates,
            int invalid,
            int failed,
            int classificationFailed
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
        int classificationFailed;
    }

    private final TransactionSyncRepository repository;
    private final SameBankClient client;
    private final TransactionValidator validator;
    private final TransactionImportService importer;
    private final JsonMapper json;

    public TransactionSyncService(
            TransactionSyncRepository repository,
            SameBankClient client,
            TransactionValidator validator,
            TransactionImportService importer,
            JsonMapper json
    ) {
        this.repository = repository;
        this.client = client;
        this.validator = validator;
        this.importer = importer;
        this.json = json;
    }

    public Optional<SyncResult> syncManual(UUID userId, UUID connectionId, YearMonth month) {
        var connection = repository.activeConnection(connectionId, Objects.requireNonNull(userId))
                .orElseThrow(TransactionSyncService::notFound);
        return run(connectionId, connection, month, SyncType.MANUAL);
    }

    Optional<SyncResult> syncScheduled(UUID connectionId, YearMonth month) {
        var connection = repository.activeConnection(connectionId, null)
                .orElseThrow(TransactionSyncService::notFound);
        return run(connectionId, connection, month, SyncType.SCHEDULED);
    }

    Optional<SyncResult> syncScheduled(TransactionSyncRepository.ActiveConnection connection, YearMonth month) {
        return run(connection.id(),
                new Connection(connection.userId(), connection.externalUserId()),
                month, SyncType.SCHEDULED);
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "active bank connection not found");
    }

    private Optional<SyncResult> run(UUID connectionId, Connection connection, YearMonth month, SyncType syncType) {
        UUID runId = UUID.randomUUID();

        if (!repository.start(runId, connectionId, connection.userId(), month, syncType)) {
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
                        connection.externalUserId(),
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
                                "externalId", String.valueOf(operation == null ? null : operation.id()),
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

                        Objects.requireNonNull(outcome);
                        if (outcome == TransactionImportService.Outcome.INSERTED) {
                            stats.inserted++;
                        } else if (outcome == TransactionImportService.Outcome.CLASSIFICATION_FAILED) {
                            stats.inserted++;
                            stats.classificationFailed++;
                            errors.add(Map.of("externalId", operation.id(), "error", outcome.name()));
                        } else if (outcome == TransactionImportService.Outcome.UNCHANGED) {
                            stats.unchanged++;
                        } else {
                            stats.changedDuplicates++;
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

        SyncStatus status;
        if (!interrupted && stats.invalid == 0 && stats.failed == 0) {
            status = SyncStatus.SUCCESS;
        } else if (processed > 0) {
            status = SyncStatus.PARTIAL_SUCCESS;
        } else {
            status = SyncStatus.FAILED;
        }

        SyncResult result = new SyncResult(runId, status, stats.fetched, stats.inserted, 0,
                stats.unchanged, stats.changedDuplicates, stats.invalid, stats.failed, stats.classificationFailed);
        repository.finish(result, stats.pages, cursor, json.writeValueAsString(errors));
        if (status == SyncStatus.SUCCESS) {
            repository.markSynced(connectionId, connection.userId());
        }
        return Optional.of(result);
    }
}
