package org.example.notification;

import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import io.qameta.allure.Story;
import org.example.common.api.EventCursor;
import org.example.support.PostgresIntegrationTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

@Tag("integration")
@Epic("Уведомления")
@Feature("Хранение уведомлений")
class NotificationRepositoryIntegrationTest extends PostgresIntegrationTest {

    @Autowired
    private NotificationRepository notificationRepository;

    @Test
    @Story("Постраничный список уведомлений")
    @DisplayName("Курсор возвращает только более старые уведомления")
    @Severity(SeverityLevel.CRITICAL)
    void filtersNotificationsByPosition() {
        UUID userId = insertUser(uniqueEmail());
        UUID firstCategory = insertExpenseCategory("Категория-" + UUID.randomUUID());
        UUID secondCategory = insertExpenseCategory("Категория-" + UUID.randomUUID());
        OffsetDateTime firstCreatedAt = OffsetDateTime.of(
                2026, 11, 15, 10, 0, 0, 0, ZoneOffset.UTC
        );
        OffsetDateTime secondCreatedAt = firstCreatedAt.plusHours(1);
        UUID firstId = UUID.randomUUID();
        UUID secondId = UUID.randomUUID();
        insertNotification(firstId, userId, firstCategory, firstCreatedAt);
        insertNotification(secondId, userId, secondCategory, secondCreatedAt);

        List<Notification.Summary> page = notificationRepository.page(
                userId,
                new EventCursor.Position(secondCreatedAt, secondId),
                10
        );

        assertEquals(1, page.size());
        assertEquals(firstId, page.getFirst().id());
        assertEquals("LIMIT_80", page.getFirst().type());
        assertNotNull(page.getFirst().timestamp());
        assertEquals(
                2,
                notificationRepository.page(userId, null, 10).size()
        );
    }

    private void insertNotification(
            UUID id,
            UUID userId,
            UUID categoryId,
            OffsetDateTime createdAt
    ) {
        jdbc.update("""
                INSERT INTO notifications (
                    id, user_id, notification_type, title, message, category_id,
                    period_month, threshold, spent_amount, limit_amount, created_at
                )
                VALUES (?, ?, 'LIMIT_80', 'Лимит расходов', 'message', ?, ?, 80, ?, ?, ?)
                """,
                id,
                userId,
                categoryId,
                LocalDate.of(2026, 11, 1),
                new BigDecimal("80.0000"),
                new BigDecimal("100.0000"),
                createdAt
        );
    }

    private static String uniqueEmail() {
        return "notification-" + UUID.randomUUID() + "@example.com";
    }
}
