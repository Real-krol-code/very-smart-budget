package org.example.budget.api;

import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import io.qameta.allure.Story;
import org.example.auth.domain.Actor;
import org.example.budget.BudgetService;
import org.example.budget.domain.Category;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@Epic("Бюджеты")
@Feature("HTTP API категорий")
class BudgetControllerTest {

    @Test
    @Story("HTTP API категорий")
    @DisplayName("GET /v1/categories возвращает категории текущего пользователя")
    @Severity(SeverityLevel.CRITICAL)
    void returnsCategoriesForActor() {
        BudgetService service = mock(BudgetService.class);
        BudgetController controller = new BudgetController(service);
        UUID userId = UUID.randomUUID();
        List<Category> categories = List.of(new Category(UUID.randomUUID(), "Food"));
        when(service.categories(userId)).thenReturn(categories);

        List<Category> result = controller.categories(new Actor(userId));

        assertEquals(categories, result);
    }
}
