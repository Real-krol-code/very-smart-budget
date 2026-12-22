package org.example.transaction;

import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import io.qameta.allure.Story;
import org.example.budget.spending.SpendingService;
import org.example.common.api.ApiException;
import org.example.common.api.EventCursor;
import org.example.transaction.api.TransactionDtos.TransactionPage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Epic("Банковские операции")
@Feature("Постраничный просмотр операций")
class TransactionQueryServiceTest {

    private TransactionRepository repository;
    private SpendingService spending;
    private TransactionQueryService service;
    private final YearMonth month = YearMonth.of(2026, 11);

    @BeforeEach
    void setUp() {
        repository = mock(TransactionRepository.class);
        spending = mock(SpendingService.class);
        EventCursor cursors = new EventCursor(Base64.getEncoder().encodeToString(new byte[32]), 900);
        service = new TransactionQueryService(repository, spending, cursors);
        when(spending.start(any(YearMonth.class)))
                .thenReturn(OffsetDateTime.of(2026, 11, 1, 0, 0, 0, 0, ZoneOffset.UTC));
    }

    @Test
    @Story("Постраничный просмотр операций")
    @DisplayName("Курсор без разделителя частей отклоняется с HTTP 400")
    @Severity(SeverityLevel.NORMAL)
    void rejectsCursorWithoutSeparator() {
        String cursor = Base64.getUrlEncoder().withoutPadding()
                .encodeToString("no-separator".getBytes(StandardCharsets.UTF_8));
        ApiException e = assertThrows(ApiException.class,
                () -> service.list(UUID.randomUUID(), month, cursor, 10));
        assertEquals(HttpStatus.BAD_REQUEST, e.status());
        assertEquals("INVALID_REQUEST", e.code());
        verifyNoInteractions(repository);
    }

    @Test
    @Story("Постраничный просмотр операций")
    @DisplayName("Лимит вне 1..100 отклоняется с HTTP 400")
    @Severity(SeverityLevel.NORMAL)
    void rejectsInvalidLimit() {
        for (int limit : new int[]{0, -1, 101}) {
            ApiException e = assertThrows(ApiException.class,
                    () -> service.list(UUID.randomUUID(), month, null, limit));
            assertEquals(HttpStatus.BAD_REQUEST, e.status());
        }
        verifyNoInteractions(repository);
    }

    @Test
    @Story("Постраничный просмотр операций")
    @DisplayName("Граничные лимиты 1 и 100 допустимы, пустая выборка даёт пустую страницу")
    @Severity(SeverityLevel.CRITICAL)
    void acceptsBoundaryLimits() {
        when(repository.list(any(), any(), any(), any(), any(), any(), any(), anyInt()))
                .thenReturn(List.of());
        for (int limit : new int[]{1, 100}) {
            TransactionPage page = service.list(UUID.randomUUID(), month, null, limit);
            assertTrue(page.items().isEmpty());
            assertNull(page.nextCursor());
        }
    }
}
