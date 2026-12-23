package org.example.transaction.api;

import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import io.qameta.allure.Story;
import org.example.transaction.api.TransactionDtos.Operation;
import org.example.transaction.api.TransactionDtos.TransactionView;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Epic("Банковские операции")
@Feature("DTO операций")
class TransactionDtosTest {

    @Test
    @Story("DTO операций")
    @DisplayName("Расход преобразуется в DEBIT и сохраняет описание и категорию")
    @Severity(SeverityLevel.CRITICAL)
    void convertsExpenseToDebit() {
        UUID categoryId = UUID.randomUUID();
        TransactionView view = view(
                "EXPENSE",
                "Products",
                categoryId,
                "Food"
        );

        Operation operation = Operation.from(view);

        assertEquals("DEBIT", operation.direction());
        assertEquals("Products", operation.description());
        assertEquals(categoryId, operation.category().id());
        assertEquals("Food", operation.category().name());
        assertEquals(1234L, operation.amountMinor());
        assertEquals(view.id(), operation.id());
        assertEquals(view.version(), operation.version());
    }

    @Test
    @Story("DTO операций")
    @DisplayName("Не-расход преобразуется в CREDIT, пустое описание и отсутствие категории допустимы")
    @Severity(SeverityLevel.NORMAL)
    void convertsIncomeToCreditWithEmptyDescription() {
        TransactionView view = view("INCOME", null, null, null);

        Operation operation = Operation.from(view);

        assertEquals("CREDIT", operation.direction());
        assertEquals("", operation.description());
        assertNull(operation.category());
        assertEquals("Shop", operation.merchant());
        assertEquals("5411", operation.mcc());
    }

    private static TransactionView view(
            String type,
            String description,
            UUID categoryId,
            String categoryName
    ) {
        return new TransactionView(
                UUID.randomUUID(),
                OffsetDateTime.of(2026, 11, 15, 10, 0, 0, 0, ZoneOffset.UTC),
                new BigDecimal("12.34"),
                "RUB",
                type,
                "POSTED",
                "Shop",
                "5411",
                description,
                categoryId,
                categoryName,
                "BANK",
                "NONE",
                OffsetDateTime.of(2026, 11, 15, 10, 1, 0, 0, ZoneOffset.UTC),
                1L
        );
    }
}
