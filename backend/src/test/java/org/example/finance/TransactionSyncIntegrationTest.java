package org.example.finance;

import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import io.qameta.allure.Story;
import org.example.finance.BankDtos.BankPage;
import org.example.finance.BankDtos.BankTransactionDto;
import org.example.support.PostgresIntegrationTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.server.ResponseStatusException;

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
import static org.mockito.Mockito.when;

@Tag("integration")
@Epic("Банковские операции")
@Feature("Синхронизация с Same Bank")
class TransactionSyncIntegrationTest extends PostgresIntegrationTest {

    @Autowired
    private JdbcClient jdbcClient;

    @Autowired
    private TransactionValidator validator;

    @Autowired
    private TransactionImportService importer;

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
                eq(externalAccount(connectionId)),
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

        TransactionSyncService sync =
                new TransactionSyncService(jdbcClient, client, validator, importer);

        TransactionSyncService.SyncResult result =
                sync.syncManual(userId, connectionId, month).orElseThrow();

        assertEquals("PARTIAL_SUCCESS", result.status());
        assertEquals(3, result.fetched());
        assertEquals(2, result.inserted());
        assertEquals(1, result.invalid());
        assertEquals("PARTIAL_SUCCESS", runStatus(result.runId()));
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
                eq(externalAccount(connectionId)),
                eq(month),
                isNull()
        )).thenReturn(new BankPage(
                List.of(operation("sync-success", "99.90", month)),
                null
        ));

        TransactionSyncService sync =
                new TransactionSyncService(jdbcClient, client, validator, importer);

        TransactionSyncService.SyncResult result =
                sync.syncManual(userId, connectionId, month).orElseThrow();

        assertEquals("SUCCESS", result.status());
        assertEquals(1, result.inserted());
        assertEquals(0, result.failed());
        assertNotNull(lastSyncedAt(connectionId));
        assertEquals("[]", runErrorDetails(result.runId()));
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

        TransactionSyncService sync =
                new TransactionSyncService(jdbcClient, client, validator, importer);

        TransactionSyncService.SyncResult result =
                sync.syncManual(userId, connectionId, month).orElseThrow();

        assertEquals("FAILED", result.status());
        assertEquals("FAILED", runStatus(result.runId()));
        assertNull(lastSyncedAt(connectionId));
        assertTrue(runErrorDetails(result.runId()).contains("pageError"));
    }

    @Test
    @Story("Права доступа")
    @DisplayName("Синхронизация чужого подключения и ручной режим планировщика запрещены")
    @Severity(SeverityLevel.NORMAL)
    void rejectsForeignConnectionAndScheduledManualMode() {
        UUID userId = insertUser(uniqueEmail());
        UUID otherUserId = insertUser(uniqueEmail());
        UUID connectionId = insertBankConnection(userId, "external-" + UUID.randomUUID());
        YearMonth month = YearMonth.now(ZoneOffset.UTC);
        SameBankClient client = mock(SameBankClient.class);
        TransactionSyncService sync =
                new TransactionSyncService(jdbcClient, client, validator, importer);

        ResponseStatusException notFound = assertThrows(
                ResponseStatusException.class,
                () -> sync.syncManual(otherUserId, connectionId, month)
        );
        assertEquals(HttpStatus.NOT_FOUND, notFound.getStatusCode());

        IllegalArgumentException invalidMode = assertThrows(
                IllegalArgumentException.class,
                () -> sync.sync(connectionId, month, "MANUAL")
        );
        assertEquals(
                "Manual synchronization requires an authenticated user",
                invalidMode.getMessage()
        );
    }

    private String externalAccount(UUID connectionId) {
        return jdbc.queryForObject(
                "SELECT external_account_id FROM bank_connections WHERE id = ?",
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
