package org.example.finance;

import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import io.qameta.allure.Story;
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
        when(repository.activeConnectionIds())
                .thenReturn(List.of(running, skipped, failing, afterFailure, last));
        SyncResult result = new SyncResult(
                UUID.randomUUID(), SyncStatus.SUCCESS, 1, 1, 0, 0, 0, 0, 0, 0
        );
        when(service.syncScheduled(running, month)).thenReturn(Optional.of(result));
        when(service.syncScheduled(skipped, month)).thenReturn(Optional.empty());
        when(service.syncScheduled(failing, month))
                .thenThrow(new IllegalStateException("boom"));
        when(service.syncScheduled(afterFailure, month)).thenReturn(Optional.of(result));
        when(service.syncScheduled(last, month)).thenReturn(Optional.empty());

        scheduler.scheduledSync();

        verify(service).syncScheduled(running, month);
        verify(service).syncScheduled(skipped, month);
        verify(service).syncScheduled(failing, month);
        verify(service).syncScheduled(afterFailure, month);
        verify(service).syncScheduled(last, month);
    }

    @Test
    @Story("Планировщик синхронизации")
    @DisplayName("При отсутствии активных подключений синхронизация не запускается")
    @Severity(SeverityLevel.NORMAL)
    void doesNothingWithoutActiveConnections() {
        TransactionSyncRepository repository = mock(TransactionSyncRepository.class);
        TransactionSyncService service = mock(TransactionSyncService.class);
        SyncScheduler scheduler = new SyncScheduler(repository, service);
        when(repository.activeConnectionIds()).thenReturn(List.of());

        scheduler.scheduledSync();

        verifyNoInteractions(service);
    }
}
