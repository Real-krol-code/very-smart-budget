package org.example.budget;

import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import io.qameta.allure.Story;
import org.example.budget.CategoryRepository.Rule;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Epic("Бюджеты")
@Feature("Автоматическая классификация операций")
class OperationClassifierTest {

    private CategoryRepository categories;
    private OperationClassifier classifier;
    private UUID userId;
    private UUID categoryId;

    @BeforeEach
    void setUp() {
        categories = mock(CategoryRepository.class);
        classifier = new OperationClassifier(categories);
        userId = UUID.randomUUID();
        categoryId = UUID.randomUUID();
    }

    @Test
    @Story("Автоматическая классификация операций")
    @DisplayName("Пустое значение правила пропускается, следующее правило может сработать")
    @Severity(SeverityLevel.NORMAL)
    void skipsEmptyRuleValueAndContinues() {
        Rule empty = new Rule(UUID.randomUUID(), categoryId, "MERCHANT_EQUALS", "  ");
        Rule matching = new Rule(UUID.randomUUID(), categoryId, "MERCHANT_EQUALS", "Shop");
        when(categories.activeRules(userId, "EXPENSE")).thenReturn(List.of(empty, matching));
        when(categories.lockAvailable(userId, "EXPENSE", Set.of(categoryId))).thenReturn(true);

        var result = classifier.classify(userId, "EXPENSE", "  SHOP ", null, null);

        assertEquals(OperationClassifier.Status.MATCHED, result.status());
        assertEquals(matching.id(), result.ruleId());
        assertEquals(categoryId, result.categoryId());
    }

    @Test
    @Story("Автоматическая классификация операций")
    @DisplayName("Неизвестный тип правила не совпадает и передаёт управление следующему правилу")
    @Severity(SeverityLevel.NORMAL)
    void unknownRuleTypeDoesNotMatch() {
        Rule unknown = new Rule(UUID.randomUUID(), categoryId, "UNKNOWN", "same");
        Rule matching = new Rule(UUID.randomUUID(), categoryId, "MCC_EQUALS", "5411");
        when(categories.activeRules(userId, "EXPENSE")).thenReturn(List.of(unknown, matching));
        when(categories.lockAvailable(userId, "EXPENSE", Set.of(categoryId))).thenReturn(true);

        var result = classifier.classify(userId, "EXPENSE", "same", "5411", null);

        assertEquals(OperationClassifier.Status.MATCHED, result.status());
        assertEquals(matching.id(), result.ruleId());
    }

    @Test
    @Story("Автоматическая классификация операций")
    @DisplayName("Совпадение по неактивной категории возвращает CATEGORY_UNAVAILABLE")
    @Severity(SeverityLevel.NORMAL)
    void returnsCategoryUnavailableWhenCategoryIsLocked() {
        Rule matching = new Rule(UUID.randomUUID(), categoryId, "DESCRIPTION_CONTAINS", "dinner");
        when(categories.activeRules(userId, "EXPENSE")).thenReturn(List.of(matching));
        when(categories.lockAvailable(userId, "EXPENSE", Set.of(categoryId))).thenReturn(false);

        var result = classifier.classify(userId, "EXPENSE", null, null, "  DINNER ");

        assertEquals(OperationClassifier.Status.CATEGORY_UNAVAILABLE, result.status());
        assertEquals(matching.id(), result.ruleId());
        assertEquals(categoryId, result.categoryId());
    }

    @Test
    @Story("Автоматическая классификация операций")
    @DisplayName("Без подходящего правила возвращается NO_MATCH")
    @Severity(SeverityLevel.NORMAL)
    void returnsNoMatchWhenNoRuleMatches() {
        Rule rule = new Rule(UUID.randomUUID(), categoryId, "MCC_EQUALS", "5411");
        when(categories.activeRules(userId, "EXPENSE")).thenReturn(List.of(rule));

        var result = classifier.classify(userId, "EXPENSE", null, null, null);

        assertEquals(OperationClassifier.Status.NO_MATCH, result.status());
        assertNull(result.ruleId());
        assertNull(result.categoryId());
        verify(categories).activeRules(userId, "EXPENSE");
    }
}
