package org.example.budget.api;

import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import io.qameta.allure.Story;
import org.example.auth.domain.Actor;
import org.example.budget.BudgetService;
import org.example.budget.spending.SpendingService;
import org.example.common.api.ApiException;
import org.example.transaction.TransactionQueryService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

@Epic("Бюджеты")
@Feature("Дашборд")
class DashboardControllerTest {

    @Test
    @Story("Дашборд")
    @DisplayName("Месяц с нулевым годом отклоняется до обращения к сервисам")
    @Severity(SeverityLevel.NORMAL)
    void rejectsZeroYearMonth() {
        BudgetService budgets = mock(BudgetService.class);
        SpendingService spending = mock(SpendingService.class);
        TransactionQueryService transactions = mock(TransactionQueryService.class);
        DashboardController controller =
                new DashboardController(budgets, spending, transactions);

        ApiException exception = assertThrows(
                ApiException.class,
                () -> controller.dashboard(new Actor(UUID.randomUUID()), "0000-01")
        );

        assertEquals(HttpStatus.BAD_REQUEST, exception.status());
        assertEquals("INVALID_REQUEST", exception.code());
        verifyNoInteractions(budgets, spending, transactions);
    }
}
