package org.example.finance;

import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import io.qameta.allure.Story;
import org.example.auth.domain.Actor;
import org.example.budget.SpendingService;
import org.example.finance.TransactionDtos.CategoryChange;
import org.example.finance.TransactionDtos.Operation;
import org.example.finance.TransactionDtos.TransactionPage;
import org.example.finance.TransactionDtos.TransactionView;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Epic("Банковские операции")
@Feature("HTTP API операций")
class TransactionControllerTest {

    private TransactionQueryService service;
    private CategoryAssignmentService assignment;
    private SpendingService spending;
    private TransactionController controller;
    private UUID userId;
    private UUID transactionId;

    @BeforeEach
    void setUp() {
        service = mock(TransactionQueryService.class);
        assignment = mock(CategoryAssignmentService.class);
        spending = mock(SpendingService.class);
        controller = new TransactionController(service, assignment, spending);
        userId = UUID.randomUUID();
        transactionId = UUID.randomUUID();
    }

    @Test
    @Story("HTTP API операций")
    @DisplayName("Без месяца используется текущий месяц")
    @Severity(SeverityLevel.NORMAL)
    void usesCurrentMonthWhenMonthIsAbsent() {
        YearMonth current = YearMonth.of(2026, 11);
        when(spending.currentMonth()).thenReturn(current);
        TransactionPage page = new TransactionPage(List.of(), null, 50);
        when(service.list(userId, current, null, 50, null, null)).thenReturn(page);

        assertEquals(page, controller.list(new Actor(userId), null, null, 50, null, null));
        verify(service).list(userId, current, null, 50, null, null);
    }

    @Test
    @Story("HTTP API операций")
    @DisplayName("Некорректный месяц отклоняется с HTTP 400")
    @Severity(SeverityLevel.NORMAL)
    void rejectsInvalidMonth() {
        for (String month : new String[]{"2026-13", "invalid", "2026-1"}) {
            ResponseStatusException exception = assertThrows(
                    ResponseStatusException.class,
                    () -> controller.list(new Actor(userId), month, null, 50, null, null)
            );
            assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
            assertEquals("month must be YYYY-MM", exception.getReason());
        }
        verifyNoInteractions(service);
    }

    @Test
    @Story("HTTP API операций")
    @DisplayName("Валидный месяц фильтрует запрос")
    @Severity(SeverityLevel.CRITICAL)
    void parsesValidMonth() {
        YearMonth month = YearMonth.of(2026, 11);
        TransactionPage page = new TransactionPage(List.of(), null, 200);
        UUID categoryId = UUID.randomUUID();
        when(service.list(userId, month, "cursor", 200, categoryId, "EXPENSE"))
                .thenReturn(page);

        assertEquals(
                page,
                controller.list(
                        new Actor(userId), "2026-11", "cursor", 200, categoryId, "EXPENSE"
                )
        );
    }

    @Test
    @Story("HTTP API операций")
    @DisplayName("Лимит вне диапазона 1..200 отклоняется с HTTP 400")
    @Severity(SeverityLevel.NORMAL)
    void rejectsInvalidLimit() {
        for (int limit : new int[]{0, -1, 201}) {
            ResponseStatusException exception = assertThrows(
                    ResponseStatusException.class,
                    () -> controller.list(
                            new Actor(userId), "2026-11", null, limit, null, null
                    )
            );
            assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
            assertEquals("limit must be 1..200", exception.getReason());
        }
        verifyNoInteractions(service);
    }

    @Test
    @Story("HTTP API операций")
    @DisplayName("Верхняя граница лимита допустима")
    @Severity(SeverityLevel.CRITICAL)
    void acceptsBoundaryLimits() {
        YearMonth month = YearMonth.of(2026, 11);
        for (int limit : new int[]{1, 200}) {
            TransactionPage page = new TransactionPage(List.of(), null, limit);
            when(service.list(userId, month, null, limit, null, null)).thenReturn(page);
            assertEquals(
                    page,
                    controller.list(new Actor(userId), "2026-11", null, limit, null, null)
            );
        }
    }

    @Test
    @Story("HTTP API операций")
    @DisplayName("Получение операции и смена категории делегируются сервисам")
    @Severity(SeverityLevel.CRITICAL)
    void delegatesGetAndCategoryAssignment() {
        TransactionView view = view();
        CategoryChange change = new CategoryChange(Operation.from(view), List.of());
        UUID categoryId = UUID.randomUUID();
        when(service.get(userId, transactionId)).thenReturn(view);
        when(assignment.manual(userId, transactionId, categoryId, 3L)).thenReturn(change);

        assertEquals(view, controller.get(new Actor(userId), transactionId));
        assertEquals(
                change,
                controller.assignCategory(
                        new Actor(userId),
                        transactionId,
                        new ChangeCategoryRequest(categoryId, 3L)
                )
        );
    }

    private TransactionView view() {
        return new TransactionView(
                transactionId,
                OffsetDateTime.of(2026, 11, 15, 10, 0, 0, 0, ZoneOffset.UTC),
                new BigDecimal("10.00"),
                "RUB",
                "EXPENSE",
                "POSTED",
                "Shop",
                "5411",
                "desc",
                null,
                null,
                "BANK",
                "NONE",
                OffsetDateTime.of(2026, 11, 15, 10, 1, 0, 0, ZoneOffset.UTC),
                1L
        );
    }
}
