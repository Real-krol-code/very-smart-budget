package org.example.history;

import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import io.qameta.allure.Story;
import org.example.support.PostgresIntegrationTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

@Tag("integration")
@Epic("История категорий")
@Feature("Чтение событий истории")
class HistoryRepositoryIntegrationTest extends PostgresIntegrationTest {

    @Autowired
    private HistoryRepository historyRepository;

    @Test
    @Story("Снапшоты категорий")
    @DisplayName("Событие с отсутствующей прежней категорией читается с null в previousCategory")
    @Severity(SeverityLevel.NORMAL)
    void readsHistoryEventWithMissingPreviousCategorySnapshot() {
        UUID userId = insertUser(uniqueEmail());
        UUID eventId = UUID.randomUUID();
        UUID newCategoryId = UUID.randomUUID();
        OffsetDateTime changedAt = OffsetDateTime.now(ZoneOffset.UTC);
        jdbc.update("""
                INSERT INTO transaction_category_history (
                    id, transaction_id, transaction_occurred_at, user_id,
                    previous_category_snapshot, new_category_snapshot,
                    changed_by_user_id, changed_at
                )
                VALUES (?, ?, ?, ?, NULL, CAST(? AS jsonb), ?, ?)
                """,
                eventId,
                UUID.randomUUID(),
                changedAt,
                userId,
                "{\"id\":\"" + newCategoryId + "\",\"name\":\"New\"}",
                userId,
                changedAt
        );

        HistoryEvent event = historyRepository.find(userId, eventId).orElseThrow();

        assertEquals(eventId, event.id());
        assertNull(event.previousCategory());
        assertNotNull(event.newCategory());
        assertEquals(newCategoryId, event.newCategory().id());
        assertEquals("New", event.newCategory().name());
        assertNull(event.objectUrl());
        assertEquals("USER", event.initiator().type());
        assertEquals(userId, event.initiator().id());
    }

    private static String uniqueEmail() {
        return "history-" + UUID.randomUUID() + "@example.com";
    }
}
