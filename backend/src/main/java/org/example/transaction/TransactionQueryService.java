package org.example.transaction;

import org.example.budget.spending.SpendingService;
import org.example.common.api.ApiException;
import org.example.common.api.EventCursor;
import org.example.transaction.api.TransactionDtos.Operation;
import org.example.transaction.api.TransactionDtos.TransactionPage;
import org.example.transaction.api.TransactionDtos.TransactionView;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;

@Service
public class TransactionQueryService {

    private static final int TOP_EXPENSES_COUNT = 10;

    private final TransactionRepository repository;
    private final SpendingService spending;
    private final EventCursor cursors;

    public TransactionQueryService(TransactionRepository repository, SpendingService spending, EventCursor cursors) {
        this.repository = repository;
        this.spending = spending;
        this.cursors = cursors;
    }

    public TransactionPage list(UUID userId, YearMonth month, String cursor, int limit) {
        OffsetDateTime from = spending.start(month);
        OffsetDateTime to = spending.start(month.plusMonths(1));
        String scope = "transactions/" + userId + "/" + month;
        EventCursor.Position pos = cursors.decode(cursor, scope, limit);
        var rows = repository.list(userId, from, to, null, null,
                pos == null ? null : pos.time(), pos == null ? null : pos.id(), limit + 1);
        List<Operation> items = rows.stream().map(Operation::from).toList();
        var page = cursors.page(items, limit, scope);
        return new TransactionPage(page.items(), page.nextCursor());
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
}
