package org.example.samebank;

import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import io.qameta.allure.Story;
import org.example.samebank.BankModels.BankTransaction;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Epic("Same Bank API")
@Feature("Хранилище банковских транзакций")
class BankStoreTest {
    private final BankStore store = new BankStore();
    private final YearMonth month = YearMonth.now(ZoneOffset.UTC);

    @Test
    @Story("Постраничная выдача")
    @DisplayName("Пагинация возвращает все записи без дубликатов")
    @Severity(SeverityLevel.BLOCKER)
    void paginatesAllRecordsWithoutDuplicates() {
        Set<String> ids = new HashSet<>();
        String cursor = null;
        int pages = 0;
        do {
            var page = store.page("ext-user-1", month, cursor, 50);
            pages++;
            page.items().forEach(t -> assertTrue(ids.add(t.id()), "duplicate id: " + t.id()));
            cursor = page.nextCursor();
        } while (cursor != null);
        assertEquals(120, ids.size());
        assertEquals(3, pages);
    }

    @Test
    @Story("Постраничная выдача")
    @DisplayName("Пользователь без операций получает пустую страницу")
    @Severity(SeverityLevel.NORMAL)
    void emptyUserReturnsEmptyPage() {
        var page = store.page("ext-user-empty", month, null, 50);
        assertTrue(page.items().isEmpty());
        assertNull(page.nextCursor());
    }

    @Test
    @Story("Валидация курсора")
    @DisplayName("Некорректный курсор отклоняется")
    @Severity(SeverityLevel.NORMAL)
    void badCursorRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> store.page("ext-user-1", month, "not-a-cursor", 50));
    }

    @Test
    @Story("Валидация курсора")
    @DisplayName("Некорректный Base64-курсор отклоняется")
    @Severity(SeverityLevel.NORMAL)
    void invalidBase64CursorIsRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> store.page("ext-user-1", month, "%%%", 50));
    }

    @Test
    @Story("QA-инъекция сбоев")
    @DisplayName("Глобальный сбой доступен при externalUserId = null")
    @Severity(SeverityLevel.NORMAL)
    void globalFaultIsAvailableForNullExternalUser() {
        store.setFault("HTTP_500", 0L, 1, null);

        BankStore.Fault fault = store.consumeFault(null);

        assertNotNull(fault);
        assertEquals("HTTP_500", fault.mode());
        assertNull(store.consumeFault(null));
    }

    @Test
    @Story("Постраничная выдача")
    @DisplayName("Операции без даты и из другого месяца не попадают в страницу")
    @Severity(SeverityLevel.NORMAL)
    void filtersNullDatesAndOtherMonths() {
        OffsetDateTime at = month.atDay(15).atTime(10, 0).atOffset(ZoneOffset.UTC);
        String user = "filter-user";
        store.upsert(user, transaction("no-date", null));
        store.upsert(user, transaction("other-month", at.plusMonths(1)));
        store.upsert(user, transaction("current", at));

        var page = store.page(user, month, null, 50);

        assertEquals(1, page.items().size());
        assertEquals("current", page.items().getFirst().id());
    }

    @Test
    @Story("Постраничная выдача")
    @DisplayName("Операции с одинаковым временем сортируются и выбираются по id")
    @Severity(SeverityLevel.CRITICAL)
    void ordersEqualTimestampsById() {
        OffsetDateTime at = month.atDay(15).atTime(10, 0).atOffset(ZoneOffset.UTC);
        String user = "same-time-user";
        store.upsert(user, transaction("id-b", at));
        store.upsert(user, transaction("id-a", at));

        var first = store.page(user, month, null, 1);
        assertNotNull(first.nextCursor());
        assertEquals("id-a", first.items().getFirst().id());

        var second = store.page(user, month, first.nextCursor(), 1);

        assertEquals(1, second.items().size());
        assertEquals("id-b", second.items().getFirst().id());
        assertNull(second.nextCursor());
    }

    @Test
    @Story("Постраничная выдача")
    @DisplayName("Пустой пользователь с курсором возвращает пустую страницу")
    @Severity(SeverityLevel.NORMAL)
    void emptyUserWithCursorReturnsEmptyPage() {
        String cursor = store.page("ext-user-1", month, null, 1).nextCursor();

        var page = store.page("ext-user-empty", month, cursor, 50);

        assertTrue(page.items().isEmpty());
        assertNull(page.nextCursor());
    }

    @Test
    @Story("Обновление операции")
    @DisplayName("Повторная операция с тем же идентификатором заменяет существующую")
    @Severity(SeverityLevel.CRITICAL)
    void upsertReplacesDuplicate() {
        var before = store.page("ext-user-1", month, null, 200).items();
        BankTransaction t = before.get(0);
        store.upsert("ext-user-1", new BankTransaction(t.id(), new BigDecimal("999.99"), t.currency(),
                t.type(), t.merchantName(), t.mcc(), t.description(), t.occurredAt(), "REVERSED"));
        var after = store.page("ext-user-1", month, null, 200).items();
        assertEquals(120, after.size());
        var changed = after.stream().filter(x -> x.id().equals(t.id())).findFirst().orElseThrow();
        assertEquals(new BigDecimal("999.99"), changed.amount());
        assertEquals("REVERSED", changed.status());
    }

    private static BankTransaction transaction(String id, OffsetDateTime occurredAt) {
        return new BankTransaction(
                id,
                BigDecimal.TEN,
                "RUB",
                "EXPENSE",
                "Shop",
                "5411",
                null,
                occurredAt,
                "POSTED"
        );
    }
}
