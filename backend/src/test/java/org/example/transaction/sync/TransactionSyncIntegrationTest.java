package org.example.transaction.sync;

import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import io.qameta.allure.Story;
import org.example.integration.bank.BankDtos.BankPage;
import org.example.integration.bank.BankDtos.BankTransactionDto;
import org.example.integration.bank.SameBankClient;
import org.example.transaction.sync.TransactionSyncService.SyncResult;
import org.example.transaction.sync.TransactionSyncService.SyncStatus;
import org.example.support.PostgresIntegrationTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("integration")
@Epic("Банковские операции")
@Feature("Синхронизация с Same Bank")
class TransactionSyncIntegrationTest extends PostgresIntegrationTest {

    @Autowired
    private TransactionSyncRepository repository;

    @Autowired
    private TransactionValidator validator;

    @Autowired
    private TransactionImportService importer;

    @Autowired
    private JsonMapper json;

    @Test
    @Story("Частично успешная синхронизация")
    @DisplayName("Валидные операции сохраняются, невалидные попадают в отчёт о запуске")
    @Severity(SeverityLevel.BLOCKER)
    void reportsPartialSuccessWithInvalidRecords() {
        UUID userId = insertUser(uniqueEmail());
        UUID connectionId = insertBankConnection(userId, "external-" + UUID.randomUUID());
        YearMonth month = YearMonth.now(ZoneOffset.UTC);
        SameBankClient client = mock(SameBankClient.class);

        when(client.fetchPage(
                eq(externalUserId(connectionId)),
                eq(month),
                isNull()
        )).thenReturn(new BankPage(
                List.of(
                        operation("sync-ok-1", "15.00", month),
                        operation("sync-ok-2", "25.00", month),
                        invalidOperation("sync-bad", month)
                ),
                null
        ));

        SyncResult result = sync(client)
                .syncManual(userId, connectionId, month)
                .orElseThrow();

        assertEquals(SyncStatus.PARTIAL, result.status());
        assertEquals(3, result.received());
        assertEquals(2, result.added());
        assertEquals(1, result.rejected());
        assertEquals("PARTIAL", runStatus(result.runId()));
        assertEquals("MANUAL", syncType(result.runId()));
        assertNull(lastSyncedAt(connectionId));
        assertTrue(runErrorDetails(result.runId()).contains("sync-bad"));
    }

    @Test
    @Story("Успешная синхронизация")
    @DisplayName("Успешная синхронизация сохраняет операции и обновляет дату последней синхронизации")
    @Severity(SeverityLevel.CRITICAL)
    void updatesConnectionAfterSuccessfulSync() {
        UUID userId = insertUser(uniqueEmail());
        UUID connectionId = insertBankConnection(userId, "external-" + UUID.randomUUID());
        YearMonth month = YearMonth.now(ZoneOffset.UTC);
        SameBankClient client = mock(SameBankClient.class);

        when(client.fetchPage(
                eq(externalUserId(connectionId)),
                eq(month),
                isNull()
        )).thenReturn(new BankPage(
                List.of(operation("sync-success", "99.90", month)),
                null
        ));

        SyncResult result = sync(client)
                .syncManual(userId, connectionId, month)
                .orElseThrow();

        assertEquals(SyncStatus.COMPLETE, result.status());
        assertEquals(1, result.received());
        assertEquals(1, result.added());
        assertEquals(0, result.unprocessed());
        assertEquals(0, result.rejected());
        assertNotNull(lastSyncedAt(connectionId));
        assertEquals("[]", runErrorDetails(result.runId()));
    }

    @Test
    @Story("Плановая синхронизация")
    @DisplayName("Планировщик синхронизирует подключение без пользовательского контекста")
    @Severity(SeverityLevel.CRITICAL)
    void scheduledSyncRunsForConfiguredConnection() {
        UUID userId = insertUser(uniqueEmail());
        UUID connectionId = insertBankConnection(userId, "external-" + UUID.randomUUID());
        YearMonth month = YearMonth.now(ZoneOffset.UTC);
        SameBankClient client = mock(SameBankClient.class);

        when(client.fetchPage(
                eq(externalUserId(connectionId)),
                eq(month),
                isNull()
        )).thenReturn(new BankPage(
                List.of(operation("sync-scheduled", "10.00", month)),
                null
        ));

        SyncResult result = sync(client)
                .syncScheduled(connectionId, month)
                .orElseThrow();

        assertEquals(SyncStatus.COMPLETE, result.status());
        assertEquals(1, result.added());
        assertEquals("SCHEDULED", syncType(result.runId()));
        assertNotNull(lastSyncedAt(connectionId));
    }

    @Test
    @Story("Ошибка внешнего API")
    @DisplayName("Падение Same Bank завершает запуск синхронизации статусом FAILED и сохраняет ошибку")
    @Severity(SeverityLevel.NORMAL)
    void recordsFailureWhenBankApiFails() {
        UUID userId = insertUser(uniqueEmail());
        UUID connectionId = insertBankConnection(userId, "external-" + UUID.randomUUID());
        YearMonth month = YearMonth.now(ZoneOffset.UTC);
        SameBankClient client = mock(SameBankClient.class);

        when(client.fetchPage(any(), any(), any()))
                .thenThrow(new SameBankClient.BankApiException("network error"));

        SyncResult result = sync(client)
                .syncManual(userId, connectionId, month)
                .orElseThrow();

        assertEquals(SyncStatus.FAILED, result.status());
        assertEquals("FAILED", runStatus(result.runId()));
        assertNull(lastSyncedAt(connectionId));
        assertTrue(runErrorDetails(result.runId()).contains("pageError"));
    }

    @Test
    @Story("Права доступа")
    @DisplayName("Синхронизация чужого подключения запрещена, ручной запуск требует пользователя")
    @Severity(SeverityLevel.NORMAL)
    void rejectsForeignConnectionAndManualSyncWithoutUser() {
        UUID userId = insertUser(uniqueEmail());
        UUID otherUserId = insertUser(uniqueEmail());
        UUID connectionId = insertBankConnection(userId, "external-" + UUID.randomUUID());
        UUID unconfigured = insertBankConnection(userId, null);
        YearMonth month = YearMonth.now(ZoneOffset.UTC);
        SameBankClient client = mock(SameBankClient.class);
        TransactionSyncService sync = sync(client);

        ResponseStatusException foreign = assertThrows(
                ResponseStatusException.class,
                () -> sync.syncManual(otherUserId, connectionId, month)
        );
        assertEquals(HttpStatus.NOT_FOUND, foreign.getStatusCode());

        assertThrows(
                NullPointerException.class,
                () -> sync.syncManual(null, connectionId, month)
        );

        ResponseStatusException scheduled = assertThrows(
                ResponseStatusException.class,
                () -> sync.syncScheduled(unconfigured, month)
        );
        assertEquals(HttpStatus.NOT_FOUND, scheduled.getStatusCode());

        verifyNoInteractions(client);
    }

    private TransactionSyncService sync(SameBankClient client) {
        return new TransactionSyncService(repository, client, validator, importer, json);
    }

    private String externalUserId(UUID connectionId) {
        return jdbc.queryForObject(
                "SELECT external_user_id FROM bank_connections WHERE id = ?",
                String.class,
                connectionId
        );
    }

    private String runStatus(UUID runId) {
        return jdbc.queryForObject(
                "SELECT sync_status FROM transaction_sync_runs WHERE id = ?",
                String.class,
                runId
        );
    }

    private String syncType(UUID runId) {
        return jdbc.queryForObject(
                "SELECT sync_type FROM transaction_sync_runs WHERE id = ?",
                String.class,
                runId
        );
    }

    private String runErrorDetails(UUID runId) {
        return jdbc.queryForObject(
                "SELECT error_details::TEXT FROM transaction_sync_runs WHERE id = ?",
                String.class,
                runId
        );
    }

    private java.sql.Timestamp lastSyncedAt(UUID connectionId) {
        return jdbc.queryForObject(
                "SELECT last_synced_at FROM bank_connections WHERE id = ?",
                java.sql.Timestamp.class,
                connectionId
        );
    }

    private static BankTransactionDto operation(
            String id,
            String amount,
            YearMonth month
    ) {
        return new BankTransactionDto(
                id,
                new BigDecimal(amount),
                "RUB",
                "EXPENSE",
                "Test shop",
                "5411",
                "integration test",
                occurredAt(month),
                "POSTED"
        );
    }

    private static BankTransactionDto invalidOperation(String id, YearMonth month) {
        return new BankTransactionDto(
                id,
                new BigDecimal("-1.00"),
                "RUB",
                "EXPENSE",
                "Test shop",
                "5411",
                "invalid amount",
                occurredAt(month),
                "POSTED"
        );
    }

    private static OffsetDateTime occurredAt(YearMonth month) {
        return month.atDay(5)
                .atTime(12, 0)
                .atOffset(ZoneOffset.UTC)
                .truncatedTo(ChronoUnit.SECONDS);
    }

    private static String uniqueEmail() {
        return "sync-" + UUID.randomUUID() + "@example.com";
    }
}