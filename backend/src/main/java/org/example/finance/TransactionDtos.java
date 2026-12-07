package org.example.finance;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public final class TransactionDtos {

    private TransactionDtos() {
    }

    public record TransactionView(
            UUID id,
            OffsetDateTime occurredAt,
            BigDecimal amount,
            String currency,
            String type,
            String status,
            String merchantName,
            String mcc,
            String description,
            UUID categoryId,
            String categoryName,
            String source,
            String classificationMethod,
            OffsetDateTime importedAt,
            long version
    ) {
    }

    public record TransactionPage(
            List<TransactionView> items,
            String nextCursor,
            int limit
    ) {
    }

    public record CategoryAssignment(
            UUID categoryId,
            String reason,
            Long version
    ) {
    }
}