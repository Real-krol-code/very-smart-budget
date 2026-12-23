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
import org.example.transaction.sync.TransactionSyncService.SyncType;
import org.example.transaction.sync.TransactionSyncRepository.ActiveConnection;
import org.example.transaction.sync.TransactionSyncRepository.Connection;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Epic("Банковские операции")
@Feature("Синхронизация с Same Bank")
class TransactionSyncServiceTest {

    private static final YearMonth MONTH = YearMonth.of(2026, 11);

    private TransactionSyncRepository repository;
    private SameBankClient client;
    private TransactionValidator validator;
    private TransactionImportService importer;
    private TransactionSyncService service;
    private UUID userId;
    private UUID connectionId;
    private BankTransactionDto operation;

    @BeforeEach
    void setUp() {
        repository = mock(TransactionSyncRepository.class);
        client = mock(SameBankClient.class);
        validator = mock(TransactionValidator.class);
        importer = mock(TransactionImportService.class);
        service = new TransactionSyncService(
                repository,
                client,
                validator,
                importer,
                JsonMapper.builder().build()
        );
        userId = UUID.randomUUID();
        connectionId = UUID.randomUUID();
        operation = new BankTransactionDto(
                "external-1",
                new BigDecimal("10.00"),
                "RUB",
                "EXPENSE",
                "Shop",
                "5411",
                "description",
                MONTH.atDay(10).atTime(12, 0).atOffset(ZoneOffset.UTC),
                "POSTED"
        );
        when(repository.activeConnection(connectionId, userId))
                .thenReturn(Optional.of(new Connection(userId, "external-user")));
        when(repository.start(any(), eq(connectionId), eq(userId), eq(MONTH), eq(SyncType.MANUAL)))
                .thenReturn(true);
    }

    @Test
    @Story("Синхронизация с Same Bank")
    @DisplayName("Успешная синхронизация импортирует операцию и отмечает подключение синхронизированным")
    @Severity(SeverityLevel.CRITICAL)
    void importsOperationAndMarksConnectionSynced() {
        when(client.fetchPage("external-user", MONTH, null))
                .thenReturn(new BankPage(List.of(operation), null));
        when(validator.validate(operation, MONTH)).thenReturn(List.of());
        when(importer.importOne(userId, connectionId, operation))
                .thenReturn(TransactionImportService.Outcome.INSERTED);

        SyncResult result = service.syncManual(userId, connectionId, MONTH).orElseThrow();

        assertEquals(SyncStatus.COMPLETE, result.status());
        assertEquals(1, result.received());
        assertEquals(1, result.added());
        assertEquals(0, result.skipped());
        assertEquals(0, result.changedDuplicates());
        assertEquals(0, result.rejected());
        assertEquals(0, result.unprocessed());
        assertEquals(0, result.classificationFailed());
        verify(repository).finish(result, 1, null, "[]");
        verify(repository).markSynced(connectionId, userId);
    }

    @Test
    @Story("Синхронизация с Same Bank")
    @DisplayName("Неизменённая и изменённая дублирующая операции учитываются раздельно")
    @Severity(SeverityLevel.CRITICAL)
    void countsUnchangedAndChangedDuplicateOperations() {
        BankTransactionDto second = withId("external-2");
        when(client.fetchPage("external-user", MONTH, null))
                .thenReturn(new BankPage(List.of(operation, second), null));
        when(validator.validate(any(), eq(MONTH))).thenReturn(List.of());
        when(importer.importOne(userId, connectionId, operation))
                .thenReturn(TransactionImportService.Outcome.UNCHANGED);
        when(importer.importOne(userId, connectionId, second))
                .thenReturn(TransactionImportService.Outcome.CHANGED_DUPLICATE);

        SyncResult result = service.syncManual(userId, connectionId, MONTH).orElseThrow();

        assertEquals(SyncStatus.COMPLETE, result.status());
        assertEquals(2, result.received());
        assertEquals(0, result.added());
        assertEquals(2, result.skipped());
        assertEquals(1, result.changedDuplicates());
        verify(repository).markSynced(connectionId, userId);
    }

    @Test
    @Story("Синхронизация с Same Bank")
    @DisplayName("Ошибка автоклассификации вставленной операции отражается в результате")
    @Severity(SeverityLevel.NORMAL)
    void reportsClassificationFailure() {
        when(client.fetchPage("external-user", MONTH, null))
                .thenReturn(new BankPage(List.of(operation), null));
        when(validator.validate(operation, MONTH)).thenReturn(List.of());
        when(importer.importOne(userId, connectionId, operation))
                .thenReturn(TransactionImportService.Outcome.CLASSIFICATION_FAILED);

        SyncResult result = service.syncManual(userId, connectionId, MONTH).orElseThrow();

        assertEquals(SyncStatus.COMPLETE, result.status());
        assertEquals(1, result.added());
        assertEquals(1, result.classificationFailed());
        assertEquals(0, result.unprocessed());
    }

    @Test
    @Story("Синхронизация с Same Bank")
    @DisplayName("Невалидные операции, включая null, не импортируются и дают FAILED без успешных записей")
    @Severity(SeverityLevel.NORMAL)
    void recordsInvalidOperationsIncludingNull() {
        when(client.fetchPage("external-user", MONTH, null))
                .thenReturn(new BankPage(java.util.Arrays.asList(operation, null), null));
        when(validator.validate(operation, MONTH)).thenReturn(List.of("bad operation"));
        when(validator.validate(null, MONTH)).thenReturn(List.of("record is null"));

        SyncResult result = service.syncManual(userId, connectionId, MONTH).orElseThrow();

        assertEquals(SyncStatus.FAILED, result.status());
        assertEquals(2, result.received());
        assertEquals(2, result.rejected());
        assertEquals(0, result.added());
        verify(importer, never()).importOne(any(), any(), any());
        verify(repository, never()).markSynced(any(), any());
    }

    @Test
    @Story("Синхронизация с Same Bank")
    @DisplayName("Ошибка импорта одной операции не прерывает синхронизацию и даёт PARTIAL_SUCCESS")
    @Severity(SeverityLevel.NORMAL)
    void continuesAfterImportFailure() {
        BankTransactionDto second = withId("external-2");
        when(client.fetchPage("external-user", MONTH, null))
                .thenReturn(new BankPage(List.of(operation, second), null));
        when(validator.validate(any(), eq(MONTH))).thenReturn(List.of());
        when(importer.importOne(userId, connectionId, operation))
                .thenReturn(TransactionImportService.Outcome.INSERTED);
        when(importer.importOne(userId, connectionId, second))
                .thenThrow(new IllegalStateException("import failed"));

        SyncResult result = service.syncManual(userId, connectionId, MONTH).orElseThrow();

        assertEquals(SyncStatus.PARTIAL, result.status());
        assertEquals(2, result.received());
        assertEquals(1, result.added());
        assertEquals(1, result.unprocessed());
        verify(repository, never()).markSynced(any(), any());
    }

    @Test
    @Story("Синхронизация с Same Bank")
    @DisplayName("Отклонённая операция при наличии добавленной даёт PARTIAL, а не FAILED")
    @Severity(SeverityLevel.NORMAL)
    void validAndRejectedOperationsGivePartial() {
        BankTransactionDto second = withId("external-2");
        when(client.fetchPage("external-user", MONTH, null))
                .thenReturn(new BankPage(List.of(operation, second), null));
        when(validator.validate(operation, MONTH)).thenReturn(List.of());
        when(validator.validate(second, MONTH)).thenReturn(List.of("bad amount"));
        when(importer.importOne(userId, connectionId, operation))
                .thenReturn(TransactionImportService.Outcome.INSERTED);

        SyncResult result = service.syncManual(userId, connectionId, MONTH).orElseThrow();

        assertEquals(SyncStatus.PARTIAL, result.status());
        assertEquals(2, result.received());
        assertEquals(1, result.added());
        assertEquals(1, result.rejected());
        verify(repository, never()).markSynced(any(), any());
    }

    @Test
    @Story("Синхронизация с Same Bank")
    @DisplayName("Если запуск синхронизации уже идёт, работа не выполняется")
    @Severity(SeverityLevel.NORMAL)
    void returnsEmptyWhenRunAlreadyExists() {
        when(repository.start(any(), eq(connectionId), eq(userId), eq(MONTH), eq(SyncType.MANUAL)))
                .thenReturn(false);

        assertEquals(Optional.empty(), service.syncManual(userId, connectionId, MONTH));

        verifyNoInteractions(client, validator, importer);
        verify(repository, never()).finish(any(), any(Integer.class), any(), any());
        verify(repository, never()).markSynced(any(), any());
    }

    @Test
    @Story("Синхронизация с Same Bank")
    @DisplayName("Синхронизация читает следующие страницы по курсору")
    @Severity(SeverityLevel.CRITICAL)
    void followsCursorAcrossPages() {
        BankTransactionDto second = withId("external-2");
        when(client.fetchPage("external-user", MONTH, null))
                .thenReturn(new BankPage(List.of(operation), "next"));
        when(client.fetchPage("external-user", MONTH, "next"))
                .thenReturn(new BankPage(List.of(second), null));
        when(validator.validate(any(), eq(MONTH))).thenReturn(List.of());
        when(importer.importOne(any(), eq(connectionId), any()))
                .thenReturn(TransactionImportService.Outcome.INSERTED);

        SyncResult result = service.syncManual(userId, connectionId, MONTH).orElseThrow();

        assertEquals(SyncStatus.COMPLETE, result.status());
        assertEquals(2, result.received());
        assertEquals(2, result.added());
        verify(repository).finish(result, 2, null, "[]");
    }

    @Test
    @Story("Синхронизация с Same Bank")
    @DisplayName("Повторный курсор от банка прерывает синхронизацию и даёт FAILED")
    @Severity(SeverityLevel.NORMAL)
    void failsOnRepeatedPageCursor() {
        when(client.fetchPage("external-user", MONTH, null))
                .thenReturn(new BankPage(List.of(), "same"));
        when(client.fetchPage("external-user", MONTH, "same"))
                .thenReturn(new BankPage(List.of(), "same"));

        SyncResult result = service.syncManual(userId, connectionId, MONTH).orElseThrow();

        assertEquals(SyncStatus.FAILED, result.status());
        assertEquals(0, result.received());
        verify(repository).finish(
                eq(result),
                eq(2),
                eq("same"),
                org.mockito.ArgumentMatchers.contains("repeated page cursor")
        );
        verify(repository, never()).markSynced(any(), any());
    }

    @Test
    @Story("Синхронизация с Same Bank")
    @DisplayName("Отсутствующее или чужое подключение возвращает 404")
    @Severity(SeverityLevel.NORMAL)
    void rejectsMissingActiveConnection() {
        when(repository.activeConnection(connectionId, userId)).thenReturn(Optional.empty());

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.syncManual(userId, connectionId, MONTH)
        );

        assertEquals(HttpStatus.NOT_FOUND, exception.getStatusCode());
        verifyNoInteractions(client, validator, importer);
    }

    @Test
    @Story("Синхронизация с Same Bank")
    @DisplayName("Плановая синхронизация не требует пользователя")
    @Severity(SeverityLevel.NORMAL)
    void scheduledSyncUsesConnectionOwnerWithoutUserFilter() {
        when(repository.activeConnection(connectionId, null))
                .thenReturn(Optional.of(new Connection(userId, "external-user")));
        when(repository.start(any(), eq(connectionId), eq(userId), eq(MONTH), eq(SyncType.SCHEDULED)))
                .thenReturn(true);
        when(client.fetchPage("external-user", MONTH, null))
                .thenReturn(new BankPage(List.of(operation), null));
        when(validator.validate(operation, MONTH)).thenReturn(List.of());
        when(importer.importOne(userId, connectionId, operation))
                .thenReturn(TransactionImportService.Outcome.INSERTED);

        SyncResult result = service.syncScheduled(connectionId, MONTH).orElseThrow();

        assertEquals(SyncStatus.COMPLETE, result.status());
        verify(repository).markSynced(connectionId, userId);
    }

    @Test
    @Story("Синхронизация с Same Bank")
    @DisplayName("Планировщик передаёт активное подключение без повторного запроса владельца")
    @Severity(SeverityLevel.NORMAL)
    void scheduledSyncAcceptsLoadedActiveConnection() {
        ActiveConnection active = new ActiveConnection(connectionId, userId, "external-user");
        when(repository.start(any(), eq(connectionId), eq(userId), eq(MONTH), eq(SyncType.SCHEDULED)))
                .thenReturn(true);
        when(client.fetchPage("external-user", MONTH, null))
                .thenReturn(new BankPage(List.of(operation), null));
        when(validator.validate(operation, MONTH)).thenReturn(List.of());
        when(importer.importOne(userId, connectionId, operation))
                .thenReturn(TransactionImportService.Outcome.INSERTED);

        SyncResult result = service.syncScheduled(active, MONTH).orElseThrow();

        assertEquals(SyncStatus.COMPLETE, result.status());
        verify(repository, never()).activeConnection(any(), any());
    }

    private BankTransactionDto withId(String id) {
        return new BankTransactionDto(
                id,
                operation.amount(),
                operation.currency(),
                operation.type(),
                operation.merchantName(),
                operation.mcc(),
                operation.description(),
                operation.occurredAt(),
                operation.status()
        );
    }
}
