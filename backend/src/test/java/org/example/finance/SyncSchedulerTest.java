package org.example.finance;

import org.example.finance.TransactionSyncRepository.ActiveConnection;
import org.example.finance.TransactionSyncService.SyncResult;
import org.example.finance.TransactionSyncService.SyncStatus;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.YearMonth;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SyncSchedulerTest {

    @Mock TransactionSyncRepository repository;
    @Mock TransactionSyncService sync;
    @InjectMocks SyncScheduler scheduler;

    private final UUID id = UUID.randomUUID();
    private final ActiveConnection conn = new ActiveConnection(id, UUID.randomUUID(), "ext-1");

    @Test
    void dispatchesEachActiveConnection() {
        when(repository.activeConnections()).thenReturn(List.of(conn));
        when(sync.syncScheduled(eq(conn), any(YearMonth.class)))
                .thenReturn(Optional.of(new SyncResult(id, SyncStatus.SUCCESS, 0, 0, 0, 0, 0, 0, 0, 0)));
        scheduler.scheduledSync();
        verify(sync).syncScheduled(eq(conn), any(YearMonth.class));
    }

    @Test
    void emptyConnectionsNoSync() {
        when(repository.activeConnections()).thenReturn(List.of());
        scheduler.scheduledSync();
        verify(sync, never()).syncScheduled(any(ActiveConnection.class), any(YearMonth.class));
    }
}
