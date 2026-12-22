package org.example.transaction.sync;

import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import io.qameta.allure.Story;
import org.example.auth.domain.Actor;
import org.example.transaction.sync.TransactionSyncService.SyncResult;
import org.example.transaction.sync.TransactionSyncService.SyncStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.server.ResponseStatusException;

import java.time.YearMonth;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Epic("Банковские операции")
@Feature("HTTP API синхронизации")
class SyncControllerTest {

    private TransactionSyncService sync;
    private SyncController controller;
    private UUID userId;
    private UUID connectionId;

    @BeforeEach
    void setUp() {
        sync = mock(TransactionSyncService.class);
        controller = new SyncController(sync);
        userId = UUID.randomUUID();
        connectionId = UUID.randomUUID();
    }

    @Test
    @Story("HTTP API синхронизации")
    @DisplayName("Успешный ручной запуск возвращает 200 с результатом")
    @Severity(SeverityLevel.CRITICAL)
    void returnsSyncResultOnSuccess() {
        SyncResult result = new SyncResult(
                UUID.randomUUID(), SyncStatus.COMPLETE, 2, 1, 1, 0, 0, 0, 0
        );
        when(sync.syncManual(userId, connectionId, YearMonth.of(2026, 11)))
                .thenReturn(Optional.of(result));

        ResponseEntity<?> response = controller.run(
                new Actor(userId), connectionId, "2026-11"
        );

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals(result, response.getBody());
        verify(sync).syncManual(userId, connectionId, YearMonth.of(2026, 11));
    }

    @Test
    @Story("HTTP API синхронизации")
    @DisplayName("Некорректный месяц возвращает 400 и не вызывает сервис")
    @Severity(SeverityLevel.NORMAL)
    void rejectsInvalidMonth() {
        for (String month : new String[]{"2026-13", "not-a-month", "2026-1"}) {
            ResponseStatusException exception = assertThrows(
                    ResponseStatusException.class,
                    () -> controller.run(new Actor(userId), connectionId, month)
            );
            assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
            assertEquals("month must be YYYY-MM", exception.getReason());
        }
        verifyNoInteractions(sync);
    }

    @Test
    @Story("HTTP API синхронизации")
    @DisplayName("Уже идущая синхронизация возвращает 409 с описанием ошибки")
    @Severity(SeverityLevel.NORMAL)
    void returnsConflictWhenSyncIsAlreadyRunning() {
        when(sync.syncManual(userId, connectionId, YearMonth.of(2026, 11)))
                .thenReturn(Optional.empty());

        ResponseEntity<?> response = controller.run(
                new Actor(userId), connectionId, "2026-11"
        );

        assertEquals(HttpStatus.CONFLICT, response.getStatusCode());
        assertEquals(
                Map.of("error", "sync already running for this connection and month"),
                response.getBody()
        );
    }
}
