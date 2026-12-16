package org.example.finance;

import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import io.qameta.allure.Story;
import org.example.common.api.ApiException;
import org.example.finance.BankDtos.BankTransactionDto;
import org.example.finance.TransactionDtos.CategoryChange;
import org.example.finance.TransactionDtos.TransactionPage;
import org.example.finance.TransactionDtos.TransactionView;
import org.example.support.PostgresIntegrationTest;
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
        OffsetDateTime occurredAt = OffsetDateTime.now(ZoneOffset.UTC)
                .minusDays(1)
                .truncatedTo(ChronoUnit.SECONDS);
        BankTransactionDto operation = bankOperation("bank-op-1", "10.50", occurredAt);

        assertEquals(
                TransactionImportService.Outcome.INSERTED,
                importer.importOne(userId, connectionId, operation)
        );
        assertEquals(
                TransactionImportService.Outcome.UNCHANGED,
                importer.importOne(userId, connectionId, operation)
        );
        assertEquals(
                TransactionImportService.Outcome.CHANGED_DUPLICATE,
                importer.importOne(
                        userId,
                        connectionId,
                        bankOperation("bank-op-1", "99.99", occurredAt)
                )
        );

        TransactionPage page = query.list(
                userId,
                YearMonth.from(occurredAt),
                null,
                10,
                null,
                null
        );

        assertEquals(1, page.items().size());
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
        OffsetDateTime occurredAt = OffsetDateTime.now(ZoneOffset.UTC)
                .minusDays(2)
                .truncatedTo(ChronoUnit.SECONDS);

        importer.importOne(
                userId,
                connectionId,
                bankOperation("bank-op-" + UUID.randomUUID(), "42.00", occurredAt)
        );
        TransactionView transaction = query.list(
                userId,
                YearMonth.from(occurredAt),
                null,
                10,
                null,
                null
        ).items().getFirst();

        CategoryChange change = assignment.manual(
                userId,
                transaction.id(),
                categoryId,
                transaction.version()
        );

        TransactionView updated = query.get(userId, transaction.id());

        assertEquals(categoryId, updated.categoryId());
        assertEquals("MANUAL", updated.classificationMethod());
        assertEquals(transaction.version() + 1, updated.version());
        assertEquals(transaction.version() + 1, change.transaction().version());
        assertEquals(categoryId, change.transaction().category().id());

        Integer history = jdbc.queryForObject("""
                        SELECT COUNT(*)
                        FROM transaction_category_history
                        WHERE transaction_id = ?
                        """,
                Integer.class,
                transaction.id()
        );
        assertEquals(1, history);

        ApiException conflict = assertThrows(
                ApiException.class,
                () -> assignment.manual(
                        userId,
                        transaction.id(),
                        categoryId,
                        transaction.version()
                )
        );
        assertEquals(HttpStatus.CONFLICT, conflict.status());
        assertEquals("VERSION_CONFLICT", conflict.code());
        assertEquals(1, jdbc.queryForObject("""
                        SELECT COUNT(*)
                        FROM transaction_category_history
                        WHERE transaction_id = ?
                        """,
                Integer.class,
                transaction.id()
        ));
    }

    @Test
    @Story("Постраничный просмотр транзакций")
    @DisplayName("Курсор возвращает следующую страницу без дубликатов, фильтры проверяются")
    @Severity(SeverityLevel.CRITICAL)
    void paginatesAndValidatesFilters() {
        UUID userId = insertUser(uniqueEmail());
        UUID connectionId = insertBankConnection(userId, "external-" + UUID.randomUUID());
        OffsetDateTime base = OffsetDateTime.now(ZoneOffset.UTC)
                .minusDays(5)
                .truncatedTo(ChronoUnit.SECONDS);

        for (int i = 0; i < 3; i++) {
            importer.importOne(
                    userId,
                    connectionId,
                    bankOperation(
                            "bank-op-" + i,
                            "10.00",
                            base.plusHours(i)
                    )
            );
        }

        TransactionPage firstPage = query.list(
                userId,
                YearMonth.from(base),
                null,
                2,
                null,
                null
        );
        assertNotNull(firstPage.nextCursor());
        assertEquals(2, firstPage.items().size());

        TransactionPage secondPage = query.list(
                userId,
                YearMonth.from(base),
                firstPage.nextCursor(),
                2,
                null,
                null
        );
        assertEquals(1, secondPage.items().size());
        assertNull(secondPage.nextCursor());

        assertEquals(0, query.list(
                userId,
                YearMonth.from(base),
                null,
                10,
                null,
                "INCOME"
        ).items().size());

        ResponseStatusException invalidType = assertThrows(
                ResponseStatusException.class,
                () -> query.list(userId, YearMonth.from(base), null, 10, null, "UNKNOWN")
        );
        assertEquals(HttpStatus.BAD_REQUEST, invalidType.getStatusCode());

        ApiException notFound = assertThrows(
                ApiException.class,
                () -> query.get(userId, UUID.randomUUID())
        );
        assertEquals(HttpStatus.NOT_FOUND, notFound.status());
    }

    @Test
    @Story("Импорт банковской операции")
    @DisplayName("Импорт невозможен без external_user_id у подключения")
    @Severity(SeverityLevel.NORMAL)
    void rejectsConnectionWithoutExternalUserId() {
        UUID userId = insertUser(uniqueEmail());
        UUID connectionId = insertBankConnection(userId, null);
        OffsetDateTime occurredAt = OffsetDateTime.now(ZoneOffset.UTC)
                .minusDays(1)
                .truncatedTo(ChronoUnit.SECONDS);

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> importer.importOne(
                        userId,
                        connectionId,
                        bankOperation("bank-op-no-external", "5.00", occurredAt)
                )
        );

        assertEquals(HttpStatus.UNPROCESSABLE_CONTENT, exception.getStatusCode());
    }

    @Test
    @Story("Импорт банковской операции")
    @DisplayName("Импорт отклоняется для отсутствующего подключения")
    @Severity(SeverityLevel.NORMAL)
    void rejectsMissingConnection() {
        UUID userId = insertUser(uniqueEmail());
        OffsetDateTime occurredAt = OffsetDateTime.now(ZoneOffset.UTC)
                .minusDays(1)
                .truncatedTo(ChronoUnit.SECONDS);

        ResponseStatusException missing = assertThrows(
                ResponseStatusException.class,
                () -> importer.importOne(
                        userId,
                        UUID.randomUUID(),
                        bankOperation("bank-op-missing", "5.00", occurredAt)
                )
        );
        assertEquals(HttpStatus.NOT_FOUND, missing.getStatusCode());
    }

    @Test
    @Story("Импорт банковской операции")
    @DisplayName("Операция другого пользователя с тем же внешним идентификатором отклоняется")
    @Severity(SeverityLevel.NORMAL)
    void rejectsBankOperationOwnedByAnotherUser() {
        UUID firstUser = insertUser(uniqueEmail());
        UUID secondUser = insertUser(uniqueEmail());
        String externalUserId = "external-" + UUID.randomUUID();
        UUID firstConnection = insertBankConnection(firstUser, externalUserId);
        UUID secondConnection = insertBankConnection(secondUser, externalUserId);
        OffsetDateTime occurredAt = OffsetDateTime.now(ZoneOffset.UTC)
                .minusDays(1)
                .truncatedTo(ChronoUnit.SECONDS);
        BankTransactionDto operation =
                bankOperation("bank-op-" + UUID.randomUUID(), "10.00", occurredAt);

        assertEquals(
                TransactionImportService.Outcome.INSERTED,
                importer.importOne(firstUser, firstConnection, operation)
        );

        ResponseStatusException conflict = assertThrows(
                ResponseStatusException.class,
                () -> importer.importOne(secondUser, secondConnection, operation)
        );
        assertEquals(HttpStatus.CONFLICT, conflict.getStatusCode());
    }

    @Test
    @Story("Постраничный просмотр транзакций")
    @DisplayName("Некорректный курсор отклоняется с HTTP 400")
    @Severity(SeverityLevel.NORMAL)
    void rejectsMalformedCursor() {
        UUID userId = insertUser(uniqueEmail());
        String cursor = Base64.getUrlEncoder().withoutPadding()
                .encodeToString("cursor-without-separator".getBytes(StandardCharsets.UTF_8));

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> query.list(
                        userId,
                        YearMonth.now(ZoneOffset.UTC),
                        cursor,
                        10,
                        null,
                        null
                )
        );

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
        assertEquals("invalid cursor", exception.getReason());
    }

    @Test
    @Story("Фильтрация транзакций")
    @DisplayName("Фильтр по категории работает, а устаревшая версия не классифицируется")
    @Severity(SeverityLevel.NORMAL)
    void filtersByCategoryAndRejectsStaleClassificationUpdate() {
        UUID userId = insertUser(uniqueEmail());
        UUID connectionId = insertBankConnection(userId, "external-" + UUID.randomUUID());
        UUID categoryId = insertExpenseCategory("Категория-" + UUID.randomUUID());
        OffsetDateTime occurredAt = OffsetDateTime.now(ZoneOffset.UTC)
                .minusDays(1)
                .truncatedTo(ChronoUnit.SECONDS);
        importer.importOne(
                userId,
                connectionId,
                bankOperation("bank-op-category", "10.00", occurredAt)
        );
        TransactionView transaction = query.list(
                userId,
                YearMonth.from(occurredAt),
                null,
                10,
                null,
                null
        ).items().getFirst();

        assignment.manual(userId, transaction.id(), categoryId, transaction.version());

        TransactionPage filtered = query.list(
                userId,
                YearMonth.from(occurredAt),
                null,
                10,
                categoryId,
                null
        );
        assertEquals(1, filtered.items().size());
        assertEquals(categoryId, filtered.items().getFirst().categoryId());
        assertEquals(
                0,
                query.list(
                        userId,
                        YearMonth.from(occurredAt),
                        null,
                        10,
                        UUID.randomUUID(),
                        null
                ).items().size()
        );

        assertFalse(transactionRepository.classify(
                userId,
                transaction,
                categoryId,
                UUID.randomUUID()
        ));
    }

    private static BankTransactionDto bankOperation(
            String externalId,
            String amount,
            OffsetDateTime occurredAt
    ) {
        return new BankTransactionDto(
                externalId,
                new BigDecimal(amount),
                "RUB",
                "EXPENSE",
                "Test shop",
                "5411",
                "integration test",
                occurredAt,
                "POSTED"
        );
    }

    private static String uniqueEmail() {
        return "transaction-" + UUID.randomUUID() + "@example.com";
    }
}
