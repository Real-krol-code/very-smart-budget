package org.example.transaction;

import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import io.qameta.allure.Story;
import org.example.budget.CategoryRepository;
import org.example.budget.OperationClassifier;
import org.example.budget.spending.SpendingService;
import org.example.transaction.api.TransactionDtos.TransactionView;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Epic("Банковские операции")
@Feature("Назначение категорий")
class CategoryAssignmentServiceTest {

    private CategoryRepository categories;
    private TransactionRepository repository;
    private TransactionQueryService transactions;
    private SpendingService spending;
    private OperationClassifier classifier;
    private CategoryAssignmentService service;
    private UUID userId;
    private UUID transactionId;
    private UUID categoryId;
    private YearMonth month;
    private OffsetDateTime occurredAt;

    @BeforeEach
    void setUp() {
        categories = mock(CategoryRepository.class);
        repository = mock(TransactionRepository.class);
        transactions = mock(TransactionQueryService.class);
        spending = mock(SpendingService.class);
        classifier = mock(OperationClassifier.class);
        service = new CategoryAssignmentService(
                categories, repository, transactions, spending, classifier
        );
        userId = UUID.randomUUID();
        transactionId = UUID.randomUUID();
        categoryId = UUID.randomUUID();
        month = YearMonth.of(2026, 11);
        occurredAt = OffsetDateTime.of(2026, 11, 15, 10, 0, 0, 0, ZoneOffset.UTC);
    }

    @Test
    @Story("Назначение категорий")
    @DisplayName("Устаревшая версия операции не классифицируется")
    @Severity(SeverityLevel.NORMAL)
    void skipsClassificationForStaleVersion() {
        when(transactions.lock(userId, transactionId))
                .thenReturn(view(2L, null, "NONE"));

        assertEquals(
                OperationClassifier.Status.NO_MATCH,
                service.automatic(userId, transactionId, 1L)
        );

        verifyNoInteractions(classifier, spending);
    }

    @Test
    @Story("Назначение категорий")
    @DisplayName("Операция с уже назначенной категорией не классифицируется")
    @Severity(SeverityLevel.NORMAL)
    void skipsClassificationWhenCategoryAlreadyAssigned() {
        when(transactions.lock(userId, transactionId))
                .thenReturn(view(1L, categoryId, "NONE"));

        assertEquals(
                OperationClassifier.Status.NO_MATCH,
                service.automatic(userId, transactionId, 1L)
        );

        verifyNoInteractions(classifier, spending);
    }

    @Test
    @Story("Назначение категорий")
    @DisplayName("Операция с ручной классификацией не классифицируется повторно")
    @Severity(SeverityLevel.NORMAL)
    void skipsClassificationWhenMethodIsNotNone() {
        when(transactions.lock(userId, transactionId))
                .thenReturn(view(1L, null, "MANUAL"));

        assertEquals(
                OperationClassifier.Status.NO_MATCH,
                service.automatic(userId, transactionId, 1L)
        );

        verifyNoInteractions(classifier, spending);
    }

    @Test
    @Story("Назначение категорий")
    @DisplayName("Несовпадение классификатора возвращается без изменения операции")
    @Severity(SeverityLevel.NORMAL)
    void returnsClassifierNoMatch() {
        when(transactions.lock(userId, transactionId))
                .thenReturn(view(1L, null, "NONE"));
        when(classifier.classify(userId, "EXPENSE", "Shop", "5411", "desc"))
                .thenReturn(new OperationClassifier.Result(
                        OperationClassifier.Status.NO_MATCH, null, null
                ));

        assertEquals(
                OperationClassifier.Status.NO_MATCH,
                service.automatic(userId, transactionId, 1L)
        );

        verify(repository, never()).classify(any(), any(), any(), any());
        verifyNoInteractions(spending);
    }

    @Test
    @Story("Назначение категорий")
    @DisplayName("Совпадение классификатора и успешная запись возвращают MATCHED")
    @Severity(SeverityLevel.CRITICAL)
    void appliesMatchedClassification() {
        when(transactions.lock(userId, transactionId))
                .thenReturn(view(1L, null, "NONE"));
        when(spending.monthOf(occurredAt)).thenReturn(month);
        UUID ruleId = UUID.randomUUID();
        when(classifier.classify(userId, "EXPENSE", "Shop", "5411", "desc"))
                .thenReturn(new OperationClassifier.Result(
                        OperationClassifier.Status.MATCHED, ruleId, categoryId
                ));
        when(spending.read(eq(userId), eq(month), eq(Set.of(categoryId))))
                .thenReturn(Map.of());
        when(repository.classify(eq(userId), any(), eq(categoryId), eq(ruleId)))
                .thenReturn(true);

        assertEquals(
                OperationClassifier.Status.MATCHED,
                service.automatic(userId, transactionId, 1L)
        );

        verify(spending).lockMonth(userId, month);
        verify(spending).finish(eq(userId), eq(month), any());
    }

    @Test
    @Story("Назначение категорий")
    @DisplayName("Неудачная запись классификации возвращает NO_MATCH")
    @Severity(SeverityLevel.NORMAL)
    void returnsNoMatchWhenClassifyUpdateLoses() {
        when(transactions.lock(userId, transactionId))
                .thenReturn(view(1L, null, "NONE"));
        when(spending.monthOf(occurredAt)).thenReturn(month);
        UUID ruleId = UUID.randomUUID();
        when(classifier.classify(userId, "EXPENSE", "Shop", "5411", "desc"))
                .thenReturn(new OperationClassifier.Result(
                        OperationClassifier.Status.MATCHED, ruleId, categoryId
                ));
        when(spending.read(eq(userId), eq(month), eq(Set.of(categoryId))))
                .thenReturn(Map.of());
        when(repository.classify(eq(userId), any(), eq(categoryId), eq(ruleId)))
                .thenReturn(false);

        assertEquals(
                OperationClassifier.Status.NO_MATCH,
                service.automatic(userId, transactionId, 1L)
        );

        verify(spending, never()).finish(any(), any(), any());
    }

    @Test
    @Story("Назначение категорий")
    @DisplayName("Недоступность категории от классификатора возвращается как есть")
    @Severity(SeverityLevel.NORMAL)
    void returnsClassifierCategoryUnavailable() {
        when(transactions.lock(userId, transactionId))
                .thenReturn(view(1L, null, "NONE"));
        when(classifier.classify(userId, "EXPENSE", "Shop", "5411", "desc"))
                .thenReturn(new OperationClassifier.Result(
                        OperationClassifier.Status.CATEGORY_UNAVAILABLE, null, null
                ));

        assertEquals(
                OperationClassifier.Status.CATEGORY_UNAVAILABLE,
                service.automatic(userId, transactionId, 1L)
        );

        verifyNoInteractions(spending, repository);
    }

    private TransactionView view(long version, UUID assignedCategory, String method) {
        return new TransactionView(
                transactionId,
                occurredAt,
                new BigDecimal("10.00"),
                "RUB",
                "EXPENSE",
                "POSTED",
                "Shop",
                "5411",
                "desc",
                assignedCategory,
                assignedCategory == null ? null : "Category",
                "BANK",
                method,
                occurredAt,
                version
        );
    }
}
