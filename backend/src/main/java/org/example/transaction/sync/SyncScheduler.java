package org.example.transaction.sync;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.UUID;

@Component
public class SyncScheduler {
    private static final Logger log = LoggerFactory.getLogger(SyncScheduler.class);
    private final TransactionSyncRepository repository;
    private final TransactionSyncService sync;

    public SyncScheduler(TransactionSyncRepository repository, TransactionSyncService sync) {
        this.repository = repository;
        this.sync = sync;
    }

    @Scheduled(cron = "${sync.cron}")
    public void scheduledSync() {
        YearMonth month = YearMonth.now(ZoneOffset.UTC);
        for (var connection : repository.activeConnections()) {
            UUID id = connection.id();
            try {
                sync.syncScheduled(connection, month).ifPresentOrElse(
                        r -> log.info("sync {} {}: {}", id, month, r),
                        () -> log.info("sync {} {} skipped: already running", id, month));
            } catch (Exception e) {
                log.error("sync {} {} failed", id, month, e);
            }
        }
    }
}