package org.example.transaction.sync;

import org.example.integration.bank.SameBankClient;
import org.example.transaction.sync.TransactionSyncRepository.Connection;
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

    public enum SyncStatus { COMPLETE, PARTIAL, FAILED }
    enum SyncType { MANUAL, SCHEDULED }

    public record SyncResult(
            UUID runId, SyncStatus status,
            int received, int added, int skipped, int rejected, int unprocessed,
            int changedDuplicates, int classificationFailed
    ) {}

    private static final class Stats {
        int pages;
        int received;
        int added;
        int unchanged;
        int changedDuplicates;
        int rejected;
        int unprocessed;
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
                    stats.received++;

                    var problems = validator.validate(operation, month);

                    if (!problems.isEmpty()) {
                        stats.rejected++;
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
                            stats.added++;
                        } else if (outcome == TransactionImportService.Outcome.CLASSIFICATION_FAILED) {
                            stats.added++;
                            stats.classificationFailed++;
                            errors.add(Map.of("externalId", operation.id(), "error", outcome.name()));
                        } else if (outcome == TransactionImportService.Outcome.UNCHANGED) {
                            stats.unchanged++;
                        } else {
                            stats.changedDuplicates++;
                        }
                    } catch (Exception exception) {
                        stats.unprocessed++;
                        errors.add(Map.of(
                                "externalId", String.valueOf(operation.id()),
                                "error", String.valueOf(exception.getMessage())
                        ));
                        interrupted = true;
                        break;
                    }
                }

                if (interrupted) {
                    break;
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

        int skipped = stats.unchanged + stats.changedDuplicates;
        int processed = stats.added + skipped;

        SyncStatus status;
        // An unprocessed record always sets interrupted above, so the extra
        // unprocessed check here was redundant and created an unreachable branch.
        if (!interrupted && stats.rejected == 0) {
            status = SyncStatus.COMPLETE;
        } else if (processed > 0) {
            status = SyncStatus.PARTIAL;
        } else {
            status = SyncStatus.FAILED;
        }

        SyncResult result = new SyncResult(runId, status, stats.received, stats.added, skipped,
                stats.rejected, stats.unprocessed, stats.changedDuplicates, stats.classificationFailed);
        repository.finish(result, stats.pages, cursor, json.writeValueAsString(errors));
        if (status == SyncStatus.COMPLETE) {
            repository.markSynced(connectionId, connection.userId());
        }
        return Optional.of(result);
    }
}
