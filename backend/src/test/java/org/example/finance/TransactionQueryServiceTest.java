package org.example.finance;

import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import io.qameta.allure.Story;
import org.example.budget.SpendingService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Epic("Банковские операции")
@Feature("Постраничный просмотр операций")
class TransactionQueryServiceTest {

    @Test
    @Story("Постраничный просмотр операций")
    @DisplayName("Курсор без разделителя частей отклоняется с HTTP 400")
    @Severity(SeverityLevel.NORMAL)
    void rejectsCursorWithoutSeparator() {
        TransactionRepository repository = mock(TransactionRepository.class);
        SpendingService spending = mock(SpendingService.class);
        TransactionQueryService service =
                new TransactionQueryService(repository, spending);
        YearMonth month = YearMonth.of(2026, 11);
        when(spending.start(any(YearMonth.class)))
                .thenReturn(OffsetDateTime.of(2026, 11, 1, 0, 0, 0, 0, ZoneOffset.UTC));
        String cursor = Base64.getUrlEncoder().withoutPadding()
                .encodeToString("no-separator".getBytes(StandardCharsets.UTF_8));

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.list(UUID.randomUUID(), month, cursor, 10, null, null)
        );

        assertEquals(HttpStatus.BAD_REQUEST, exception.getStatusCode());
        assertEquals("invalid cursor", exception.getReason());
        verifyNoInteractions(repository);
    }
}
