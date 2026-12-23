package org.example.notification;

import org.example.budget.domain.Category;
import org.example.common.api.EventCursor;

import java.time.OffsetDateTime;
import java.util.UUID;

public record Notification(UUID id, String type, String text, OffsetDateTime createdAt,
                               String month, Category category, long spentMinor, long limitMinor,
                               String currency, String objectUrl) {
    public record Summary(UUID id, String type, String text, OffsetDateTime createdAt) implements EventCursor.Entry {
        public OffsetDateTime timestamp() { return createdAt; }
    }
}
