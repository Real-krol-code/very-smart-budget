package org.example.finance;

import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import io.qameta.allure.Story;
import org.example.finance.TransactionSyncRepository.ActiveConnection;
import org.example.finance.TransactionSyncService.SyncResult;
import org.example.finance.TransactionSyncService.SyncStatus;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Epic("Банковские операции")
@Feature("Планировщик синхронизации")
class SyncSchedulerTest {

    @Test
    @Story("Планировщик синхронизации")
    @DisplayName("Планировщик синхронизирует каждое активное подключение и переживает ошибку одного из них")
    @Severity(SeverityLevel.NORMAL)
    void syncsEveryActiveConnectionAndContinuesAfterFailure() {
        TransactionSyncRepository repository = mock(TransactionSyncRepository.class);
        TransactionSyncService service = mock(TransactionSyncService.class);
        SyncScheduler scheduler = new SyncScheduler(repository, service);
        UUID running = UUID.randomUUID();
        UUID skipped = UUID.randomUUID();
        UUID failing = UUID.randomUUID();
        UUID afterFailure = UUID.randomUUID();
        UUID last = UUID.randomUUID();
        YearMonth month = YearMonth.now(ZoneOffset.UTC);
        ActiveConnection runningConnection = activeConnection(running);
        ActiveConnection skippedConnection = activeConnection(skipped);
        ActiveConnection failingConnection = activeConnection(failing);
        ActiveConnection afterFailureConnection = activeConnection(afterFailure);
        ActiveConnection lastConnection = activeConnection(last);
        when(repository.activeConnections()).thenReturn(List.of(
                runningConnection,
                skippedConnection,
                failingConnection,
                afterFailureConnection,
                lastConnection
        ));
        SyncResult result = new SyncResult(
                UUID.randomUUID(), SyncStatus.SUCCESS, 1, 1, 0, 0, 0, 0, 0, 0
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
        TransactionSyncRepository repository = mock(TransactionSyncRepository.class);
        TransactionSyncService service = mock(TransactionSyncService.class);
        SyncScheduler scheduler = new SyncScheduler(repository, service);
        when(repository.activeConnections()).thenReturn(List.of());

        scheduler.scheduledSync();

        verifyNoInteractions(service);
    }

    private static ActiveConnection activeConnection(UUID id) {
        return new ActiveConnection(id, UUID.randomUUID(), "external-" + id);
    }
}
