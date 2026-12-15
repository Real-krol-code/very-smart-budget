package org.example.notification;

import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import io.qameta.allure.Story;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

@Epic("Уведомления")
@Feature("Модель уведомлений")
class NotificationTest {

    @Test
    @Story("Модель уведомлений")
    @DisplayName("Summary.timestamp возвращает время создания уведомления")
    @Severity(SeverityLevel.CRITICAL)
    void summaryTimestampReturnsCreatedAt() {
        OffsetDateTime createdAt =
                OffsetDateTime.of(2026, 11, 15, 10, 0, 0, 0, ZoneOffset.UTC);
        Notification.Summary summary = new Notification.Summary(
                UUID.randomUUID(),
                "LIMIT_80",
                "text",
                createdAt
        );

        assertEquals(createdAt, summary.timestamp());
    }
}
