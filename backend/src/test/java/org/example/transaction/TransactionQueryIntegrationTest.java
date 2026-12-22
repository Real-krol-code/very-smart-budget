package org.example.transaction;

import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import io.qameta.allure.Story;
import org.example.common.api.ApiException;
import org.example.integration.bank.BankDtos.BankTransactionDto;
import org.example.transaction.api.TransactionDtos.CategoryChange;
import org.example.transaction.api.TransactionDtos.Operation;
import org.example.transaction.api.TransactionDtos.TransactionPage;
import org.example.transaction.api.TransactionDtos.TransactionView;
import org.example.support.PostgresIntegrationTest;
import org.example.transaction.sync.TransactionImportService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

@Tag("integration")
@Epic("Банковские операции")
@Feature("Импорт и просмотр транзакций")
class TransactionQueryIntegrationTest extends PostgresIntegrationTest {

    @Autowired
    private TransactionImportService importer;

    @Autowired
    private TransactionQueryService query;

    @Autowired
    private CategoryAssignmentService assignment;

    @Autowired
    private TransactionRepository transactionRepository;

    @Test
    @Story("Идемпотентный импорт банковской операции")
    @DisplayName("Повторный импорт не создаёт дубликат и распознаёт изменение операции")
    @Severity(SeverityLevel.BLOCKER)
    void importsBankOperationExactlyOnce() {
        UUID userId = insertUser(uniqueEmail());
        UUID connectionId = insertBankConnection(userId, "external-" + UUID.randomUUID());
        OffsetDateTime occurredAt = OffsetDateTime.now(ZoneOffset.UTC).minusDays(1).truncatedTo(ChronoUnit.SECONDS);
        BankTransactionDto operation = bankOperation("bank-op-1", "10.50", occurredAt);

        assertEquals(TransactionImportService.Outcome.INSERTED, importer.importOne(userId, connectionId, operation));
        assertEquals(TransactionImportService.Outcome.UNCHANGED, importer.importOne(userId, connectionId, operation));
        assertEquals(TransactionImportService.Outcome.CHANGED_DUPLICATE,
                importer.importOne(userId, connectionId, bankOperation("bank-op-1", "99.99", occurredAt)));

        TransactionPage page = query.list(userId, YearMonth.from(occurredAt), null, 10);
        assertEquals(1, page.items().size());
        assertEquals(1050, page.items().getFirst().amountMinor());

        TransactionView view = query.get(userId, page.items().getFirst().id());
        assertEquals(0, view.amount().compareTo(new BigDecimal("10.50")));
        assertEquals("BANK", view.source());
        assertEquals("Test shop", view.merchantName());
        assertEquals("POSTED", view.status());
    }

    @Test
    @Story("Ручная категоризация транзакции")
    @DisplayName("Смена категории увеличивает версию и пишет историю изменений")
    @Severity(SeverityLevel.CRITICAL)
    void assignsCategoryWithHistoryAndVersionCheck() {
        UUID userId = insertUser(uniqueEmail());
        UUID connectionId = insertBankConnection(userId, "external-" + UUID.randomUUID());
        UUID categoryId = insertExpenseCategory("Категория-" + UUID.randomUUID());
        OffsetDateTime occurredAt = OffsetDateTime.now(ZoneOffset.UTC).minusDays(2).truncatedTo(ChronoUnit.SECONDS);

        importer.importOne(userId, connectionId, bankOperation("bank-op-" + UUID.randomUUID(), "42.00", occurredAt));
        Operation transaction = query.list(userId, YearMonth.from(occurredAt), null, 10).items().getFirst();

        CategoryChange change = assignment.manual(userId, transaction.id(), categoryId, transaction.version());
        TransactionView updated = query.get(userId, transaction.id());

        assertEquals(categoryId, updated.categoryId());
        assertEquals("MANUAL", updated.classificationMethod());
        assertEquals(transaction.version() + 1, updated.version());
        assertEquals(transaction.version() + 1, change.transaction().version());
        assertEquals(categoryId, change.transaction().category().id());

        Integer history = jdbc.queryForObject(
                "SELECT COUNT(*) FROM transaction_category_history WHERE transaction_id = ?",
                Integer.class, transaction.id());
        assertEquals(1, history);

        ApiException conflict = assertThrows(ApiException.class,
                () -> assignment.manual(userId, transaction.id(), categoryId, transaction.version()));
        assertEquals(HttpStatus.CONFLICT, conflict.status());
        assertEquals("VERSION_CONFLICT", conflict.code());
        assertEquals(1, jdbc.queryForObject(
                "SELECT COUNT(*) FROM transaction_category_history WHERE transaction_id = ?",
                Integer.class, transaction.id()));
    }

    @Test
    @Story("Постраничный просмотр транзакций")
    @DisplayName("Курсор возвращает следующую страницу без дубликатов")
    @Severity(SeverityLevel.CRITICAL)
    void paginatesWithoutDuplicates() {
        UUID userId = insertUser(uniqueEmail());
        UUID connectionId = insertBankConnection(userId, "external-" + UUID.randomUUID());
        OffsetDateTime base = OffsetDateTime.now(ZoneOffset.UTC).minusDays(5).truncatedTo(ChronoUnit.SECONDS);
        for (int i = 0; i < 3; i++)
            importer.importOne(userId, connectionId, bankOperation("bank-op-" + i, "10.00", base.plusHours(i)));

        TransactionPage first = query.list(userId, YearMonth.from(base), null, 2);
        assertNotNull(first.nextCursor());
        assertEquals(2, first.items().size());

        TransactionPage second = query.list(userId, YearMonth.from(base), first.nextCursor(), 2);
        assertEquals(1, second.items().size());
        assertNull(second.nextCursor());

        ApiException notFound = assertThrows(ApiException.class, () -> query.get(userId, UUID.randomUUID()));
        assertEquals(HttpStatus.NOT_FOUND, notFound.status());
    }

    @Test
    @Story("Постраничный просмотр транзакций")
    @DisplayName("Лимит вне 1..100 и битый курсор отклоняются с 400")
    @Severity(SeverityLevel.NORMAL)
    void rejectsBadLimitAndCursor() {
        UUID userId = insertUser(uniqueEmail());
        YearMonth month = YearMonth.now(ZoneOffset.UTC);

        assertEquals(HttpStatus.BAD_REQUEST,
                assertThrows(ApiException.class, () -> query.list(userId, month, null, 0)).status());
        assertEquals(HttpStatus.BAD_REQUEST,
                assertThrows(ApiException.class, () -> query.list(userId, month, null, 101)).status());

        String bad = Base64.getUrlEncoder().withoutPadding()
                .encodeToString("cursor-without-separator".getBytes(StandardCharsets.UTF_8));
        ApiException e = assertThrows(ApiException.class, () -> query.list(userId, month, bad, 10));
        assertEquals(HttpStatus.BAD_REQUEST, e.status());
        assertEquals("INVALID_REQUEST", e.code());
    }

    @Test
    @Story("Импорт банковской операции")
    @DisplayName("Импорт невозможен без external_user_id у подключения")
    @Severity(SeverityLevel.NORMAL)
    void rejectsConnectionWithoutExternalUserId() {
        UUID userId = insertUser(uniqueEmail());
        UUID connectionId = insertBankConnection(userId, null);
        OffsetDateTime occurredAt = OffsetDateTime.now(ZoneOffset.UTC).minusDays(1).truncatedTo(ChronoUnit.SECONDS);
        ResponseStatusException e = assertThrows(ResponseStatusException.class,
                () -> importer.importOne(userId, connectionId, bankOperation("bank-op-no-external", "5.00", occurredAt)));
        assertEquals(HttpStatus.UNPROCESSABLE_CONTENT, e.getStatusCode());
    }

    @Test
    @Story("Импорт банковской операции")
    @DisplayName("Импорт отклоняется для отсутствующего подключения")
    @Severity(SeverityLevel.NORMAL)
    void rejectsMissingConnection() {
        UUID userId = insertUser(uniqueEmail());
        OffsetDateTime occurredAt = OffsetDateTime.now(ZoneOffset.UTC).minusDays(1).truncatedTo(ChronoUnit.SECONDS);
        ResponseStatusException e = assertThrows(ResponseStatusException.class,
                () -> importer.importOne(userId, UUID.randomUUID(), bankOperation("bank-op-missing", "5.00", occurredAt)));
        assertEquals(HttpStatus.NOT_FOUND, e.getStatusCode());
    }

    @Test
    @Story("Импорт банковской операции")
    @DisplayName("Операция другого пользователя с тем же внешним ID отклоняется")
    @Severity(SeverityLevel.NORMAL)
    void rejectsBankOperationOwnedByAnotherUser() {
        UUID firstUser = insertUser(uniqueEmail());
        UUID secondUser = insertUser(uniqueEmail());
        String externalUserId = "external-" + UUID.randomUUID();
        UUID firstConnection = insertBankConnection(firstUser, externalUserId);
        UUID secondConnection = insertBankConnection(secondUser, externalUserId);
        OffsetDateTime occurredAt = OffsetDateTime.now(ZoneOffset.UTC).minusDays(1).truncatedTo(ChronoUnit.SECONDS);
        BankTransactionDto operation = bankOperation("bank-op-" + UUID.randomUUID(), "10.00", occurredAt);

        assertEquals(TransactionImportService.Outcome.INSERTED, importer.importOne(firstUser, firstConnection, operation));
        ResponseStatusException conflict = assertThrows(ResponseStatusException.class,
                () -> importer.importOne(secondUser, secondConnection, operation));
        assertEquals(HttpStatus.CONFLICT, conflict.getStatusCode());
    }

    @Test
    @Story("Категоризация транзакции")
    @DisplayName("Категория сохраняется, устаревшая версия не классифицируется")
    @Severity(SeverityLevel.NORMAL)
    void categoryPersistedAndStaleClassificationRejected() {
        UUID userId = insertUser(uniqueEmail());
        UUID connectionId = insertBankConnection(userId, "external-" + UUID.randomUUID());
        UUID categoryId = insertExpenseCategory("Категория-" + UUID.randomUUID());
        OffsetDateTime occurredAt = OffsetDateTime.now(ZoneOffset.UTC).minusDays(1).truncatedTo(ChronoUnit.SECONDS);
        importer.importOne(userId, connectionId, bankOperation("bank-op-category", "10.00", occurredAt));
        Operation transaction = query.list(userId, YearMonth.from(occurredAt), null, 10).items().getFirst();

        assignment.manual(userId, transaction.id(), categoryId, transaction.version());
        TransactionView view = query.get(userId, transaction.id());
        assertEquals(categoryId, view.categoryId());

        assertFalse(transactionRepository.classify(userId, view, categoryId, UUID.randomUUID()));
    }

    @Test
    @Story("Фильтрация репозитория операций")
    @DisplayName("Репозиторий применяет фильтры категории и типа независимо и совместно")
    @Severity(SeverityLevel.NORMAL)
    void repositoryFiltersByCategoryAndType() {
        UUID userId = insertUser(uniqueEmail());
        UUID connectionId = insertBankConnection(userId, "external-" + UUID.randomUUID());
        UUID categoryId = insertExpenseCategory("Фильтр-" + UUID.randomUUID());
        OffsetDateTime occurredAt = OffsetDateTime.now(ZoneOffset.UTC).minusDays(1)
                .truncatedTo(ChronoUnit.SECONDS);
        importer.importOne(userId, connectionId,
                bankOperation("bank-op-filter-" + UUID.randomUUID(), "10.00", occurredAt));
        Operation transaction = query.list(userId, YearMonth.from(occurredAt), null, 10).items().getFirst();
        assignment.manual(userId, transaction.id(), categoryId, transaction.version());
        OffsetDateTime from = occurredAt.minusHours(1);
        OffsetDateTime to = occurredAt.plusHours(1);

        assertEquals(1, transactionRepository.list(
                userId, from, to, null, null, null, null, 10).size());
        assertEquals(1, transactionRepository.list(
                userId, from, to, categoryId, null, null, null, 10).size());
        assertEquals(0, transactionRepository.list(
                userId, from, to, UUID.randomUUID(), null, null, null, 10).size());
        assertEquals(1, transactionRepository.list(
                userId, from, to, null, "EXPENSE", null, null, 10).size());
        assertEquals(0, transactionRepository.list(
                userId, from, to, null, "INCOME", null, null, 10).size());
        assertEquals(1, transactionRepository.list(
                userId, from, to, categoryId, "EXPENSE", null, null, 10).size());
    }

    private static BankTransactionDto bankOperation(String externalId, String amount, OffsetDateTime occurredAt) {
        return new BankTransactionDto(externalId, new BigDecimal(amount), "RUB", "EXPENSE",
                "Test shop", "5411", "integration test", occurredAt, "POSTED");
    }

    private static String uniqueEmail() { return "transaction-" + UUID.randomUUID() + "@example.com"; }
}
