package org.example.transaction.sync;

import io.qameta.allure.Feature;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import io.qameta.allure.Story;
import org.example.transaction.sync.TransactionSyncRepository.ActiveConnection;
import org.example.transaction.sync.TransactionSyncService.SyncResult;
import org.example.transaction.sync.TransactionSyncService.SyncStatus;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@Feature("Синхронизация транзакций")
class SyncSchedulerTest {

    @Mock
    private TransactionSyncRepository repository;

    @Mock
    private TransactionSyncService service;

    @InjectMocks
    private SyncScheduler scheduler;

    @Test
    @Story("Планировщик синхронизации")
    @DisplayName("Планировщик синхронизирует каждое активное подключение и переживает ошибку одного из них")
    @Severity(SeverityLevel.NORMAL)
    void syncsEveryActiveConnectionAndContinuesAfterFailure() {
        YearMonth month = YearMonth.now(ZoneOffset.UTC);
        ActiveConnection runningConnection = activeConnection(UUID.randomUUID());
        ActiveConnection skippedConnection = activeConnection(UUID.randomUUID());
        ActiveConnection failingConnection = activeConnection(UUID.randomUUID());
        ActiveConnection afterFailureConnection = activeConnection(UUID.randomUUID());
        ActiveConnection lastConnection = activeConnection(UUID.randomUUID());

        when(repository.activeConnections()).thenReturn(List.of(
                runningConnection,
                skippedConnection,
                failingConnection,
                afterFailureConnection,
                lastConnection
        ));

        SyncResult result = new SyncResult(
                UUID.randomUUID(), SyncStatus.COMPLETE, 1, 1, 0, 0, 0, 0, 0
        );
        when(service.syncScheduled(runningConnection, month)).thenReturn(Optional.of(result));
        when(service.syncScheduled(skippedConnection, month)).thenReturn(Optional.empty());
        when(service.syncScheduled(failingConnection, month))
                .thenThrow(new IllegalStateException("boom"));
        when(service.syncScheduled(afterFailureConnection, month)).thenReturn(Optional.of(result));
        when(service.syncScheduled(lastConnection, month)).thenReturn(Optional.empty());

        scheduler.scheduledSync();

        verify(service).syncScheduled(runningConnection, month);
        verify(service).syncScheduled(skippedConnection, month);
        verify(service).syncScheduled(failingConnection, month);
        verify(service).syncScheduled(afterFailureConnection, month);
        verify(service).syncScheduled(lastConnection, month);
    }

    @Test
    @Story("Планировщик синхронизации")
    @DisplayName("При отсутствии активных подключений синхронизация не запускается")
    @Severity(SeverityLevel.NORMAL)
    void doesNothingWithoutActiveConnections() {
        when(repository.activeConnections()).thenReturn(List.of());

        scheduler.scheduledSync();

        verify(service, never()).syncScheduled(any(ActiveConnection.class), any(YearMonth.class));
    }

    private static ActiveConnection activeConnection(UUID id) {
        return new ActiveConnection(id, UUID.randomUUID(), "external-" + id);
    }
}
