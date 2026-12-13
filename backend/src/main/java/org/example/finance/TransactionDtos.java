package org.example.finance;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.example.budget.Category;
import org.example.budget.SpendingService;
import org.example.budget.SpendingService.CategoryUsage;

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

    public record Operation(
            UUID id, OffsetDateTime occurredAt, long amountMinor, String currency, String direction,
            String description, Category category, long version,
            @JsonInclude(JsonInclude.Include.NON_NULL) String merchant,
            @JsonInclude(JsonInclude.Include.NON_NULL) String mcc
    ) {
        public static Operation from(TransactionView value) {
            Category category = value.categoryId() == null ? null
                    : new Category(value.categoryId(), value.categoryName());
            return new Operation(value.id(), value.occurredAt(), SpendingService.minor(value.amount()),
                    value.currency(), "EXPENSE".equals(value.type()) ? "DEBIT" : "CREDIT",
                    value.description() == null ? "" : value.description(), category,
                    value.version(), value.merchantName(), value.mcc());
        }
    }

    public record CategoryChange(Operation transaction, List<CategoryUsage> affectedCategories) {}
}
