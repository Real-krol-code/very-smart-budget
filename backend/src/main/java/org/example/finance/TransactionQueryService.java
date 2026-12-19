package org.example.finance;

import org.example.budget.SpendingService;
import org.example.common.api.ApiException;
import org.example.finance.TransactionDtos.Operation;
import org.example.finance.TransactionDtos.TransactionPage;
import org.example.finance.TransactionDtos.TransactionView;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.util.Base64;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Service
public class TransactionQueryService {

    private static final Set<String> TYPES =
            Set.of("INCOME", "EXPENSE", "TRANSFER");

    private static final int TOP_EXPENSES_COUNT = 10;

    private final TransactionRepository repository;
    private final SpendingService spending;

    public TransactionQueryService(TransactionRepository repository, SpendingService spending) {
        this.repository = repository;
        this.spending = spending;
    }

    public TransactionPage list(
            UUID userId,
            YearMonth month,
            String cursor,
            int limit,
            UUID categoryId,
            String type
    ) {
        if (type != null && !TYPES.contains(type)) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "invalid transaction type"
            );
        }

        OffsetDateTime from = spending.start(month);
        OffsetDateTime to = spending.start(month.plusMonths(1));

        OffsetDateTime cursorTime = null;
        UUID cursorId = null;

        if (cursor != null) {
            try {
                String decoded = new String(
                        Base64.getUrlDecoder().decode(cursor),
                        StandardCharsets.UTF_8
                );

                String[] parts = decoded.split("\\|", 2);

                if (parts.length != 2) {
                    throw new IllegalArgumentException();
                }

                cursorTime = OffsetDateTime.parse(parts[0]);
                cursorId = UUID.fromString(parts[1]);
            } catch (RuntimeException exception) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "invalid cursor"
                );
            }
        }

        var rows = repository.list(userId, from, to, categoryId, type, cursorTime, cursorId, limit + 1);
        boolean hasMore = rows.size() > limit;
        var items = hasMore ? rows.subList(0, limit) : rows;

        String nextCursor = hasMore
                ? encode(items.get(items.size() - 1))
                : null;

        return new TransactionPage(items, nextCursor, limit);
    }

    public TransactionView get(UUID user, UUID id) {
        return repository.find(user, id, false).orElseThrow(TransactionQueryService::notFound);
    }

    TransactionView lock(UUID user, UUID id) {
        return repository.find(user, id, true).orElseThrow(TransactionQueryService::notFound);
    }

    private static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Операция не найдена");
    }

    public List<Operation> topExpenses(UUID user, YearMonth month) {
        return repository.topExpenses(user, spending.start(month), spending.start(month.plusMonths(1)),
                TOP_EXPENSES_COUNT).stream().map(Operation::from).toList();
    }

    private String encode(TransactionView transaction) {
        String value = transaction.occurredAt() + "|" + transaction.id();

        return Base64.getUrlEncoder()
                .withoutPadding()
                .encodeToString(value.getBytes(StandardCharsets.UTF_8));
    }
}
