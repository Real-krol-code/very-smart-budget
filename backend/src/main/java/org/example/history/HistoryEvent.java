package org.example.history;

import org.example.budget.domain.Category;
import org.example.common.api.EventCursor;

import java.time.OffsetDateTime;
import java.util.UUID;

public record HistoryEvent(UUID id, String type, OffsetDateTime changedAt, UUID transactionId,
                        String objectUrl, Category previousCategory, Category newCategory,
                        Initiator initiator) {
    public record Summary(UUID id, String type, OffsetDateTime changedAt) implements EventCursor.Entry {
        public OffsetDateTime timestamp() { return changedAt; }
    }
    public record Initiator(String type, UUID id) {}
}
