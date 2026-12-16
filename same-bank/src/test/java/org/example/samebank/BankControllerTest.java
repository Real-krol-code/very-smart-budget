package org.example.samebank;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BankControllerTest {

    private final BankStore store = new BankStore();
    private final BankController controller = new BankController(store);
    private static final YearMonth MONTH = YearMonth.now(ZoneOffset.UTC);

    private int statusOf(Runnable r) {
        try { r.run(); return 200; }
        catch (ResponseStatusException e) { return e.getStatusCode().value(); }
    }

    @Test @DisplayName("Месяц обязателен: null/blank -> 400")
    void monthRequired() {
        assertEquals(400, statusOf(() -> controller.transactions("ext-user-1", null, null, 50)));
        assertEquals(400, statusOf(() -> controller.transactions("ext-user-1", "  ", null, 50)));
    }

    @Test @DisplayName("Неверный формат месяца -> 400")
    void monthFormat() {
        assertEquals(400, statusOf(() -> controller.transactions("ext-user-1", "2026-13", null, 50)));
    }

    @Test @DisplayName("limit вне 1..200 -> 400")
    void limitRange() {
        assertEquals(400, statusOf(() -> controller.transactions("ext-user-1", MONTH.toString(), null, 0)));
        assertEquals(400, statusOf(() -> controller.transactions("ext-user-1", MONTH.toString(), null, 201)));
    }

    @Test @DisplayName("Неизвестный externalUserId -> 404")
    void unknownUser() {
        assertEquals(404, statusOf(() -> controller.transactions("nope", MONTH.toString(), null, 50)));
    }

    @Test @DisplayName("Пустой ответ: пустая страница, nextCursor=null (А2)")
    void emptyPage() {
        var p = controller.transactions("ext-user-empty", MONTH.toString(), null, 50);
        assertTrue(p.items().isEmpty());
        assertNull(p.nextCursor());
    }

    @Test @DisplayName("Битый курсор -> 400")
    void invalidCursor() {
        assertEquals(400, statusOf(() -> controller.transactions("ext-user-1", MONTH.toString(), "!!!", 50)));
    }

    @Test @DisplayName("Пагинация: 50+50+20=120 уникальных, курсор ведёт дальше")
    void pagination() {
        var p1 = controller.transactions("ext-user-1", MONTH.toString(), null, 50);
        assertEquals(50, p1.items().size());
        assertNotNull(p1.nextCursor());
        var p2 = controller.transactions("ext-user-1", MONTH.toString(), p1.nextCursor(), 50);
        assertEquals(50, p2.items().size());
        var p3 = controller.transactions("ext-user-1", MONTH.toString(), p2.nextCursor(), 50);
        assertEquals(20, p3.items().size());
        assertNull(p3.nextCursor());
        Set<String> ids = new HashSet<>();
        p1.items().forEach(t -> ids.add(t.id()));
        p2.items().forEach(t -> ids.add(t.id()));
        p3.items().forEach(t -> ids.add(t.id()));
        assertEquals(120, ids.size());
    }

    @Test @DisplayName("Банк отдаёт и некорректные записи (валидация — на стороне backend)")
    void invalidRecordsReturned() {
        var p = controller.transactions("ext-user-invalid", MONTH.toString(), null, 50);
        assertEquals(7, p.items().size()); // 3 валидных + 4 битых
    }
}
