package org.example.transaction.api;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.example.budget.domain.Category;
import org.example.budget.spending.SpendingService;
import org.example.budget.spending.SpendingService.CategoryUsage;
import org.example.common.api.EventCursor;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public final class TransactionDtos {

    private TransactionDtos() {}

    public record TransactionView(
            UUID id, OffsetDateTime occurredAt, BigDecimal amount, String currency,
            String type, String status, String merchantName, String mcc, String description,
            UUID categoryId, String categoryName, String source, String classificationMethod,
            OffsetDateTime importedAt, long version) {}

    public record Operation(
            UUID id, OffsetDateTime occurredAt, long amountMinor, String currency, String direction,
            String description, Category category, long version,
            @JsonInclude(JsonInclude.Include.NON_NULL) String merchant,
            @JsonInclude(JsonInclude.Include.NON_NULL) String mcc) implements EventCursor.Entry {

        @Override public OffsetDateTime timestamp() { return occurredAt; }

        public static Operation from(TransactionView v) {
            Category category = v.categoryId() == null ? null : new Category(v.categoryId(), v.categoryName());
            return new Operation(v.id(), v.occurredAt(), SpendingService.minor(v.amount()), v.currency(),
                    "EXPENSE".equals(v.type()) ? "DEBIT" : "CREDIT",
                    v.description() == null ? "" : v.description(), category, v.version(),
                    v.merchantName(), v.mcc());
        }
    }

    public record TransactionPage(List<Operation> items, String nextCursor) {}

    public record CategoryChange(Operation transaction, List<CategoryUsage> affectedCategories) {}
}