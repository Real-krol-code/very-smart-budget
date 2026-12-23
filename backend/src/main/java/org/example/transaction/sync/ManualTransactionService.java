package org.example.finance;

import org.example.budget.CategoryRepository;
import org.example.budget.SpendingService;
import org.example.common.api.ApiException;
import org.example.common.application.IdempotencyService;
import org.example.finance.TransactionDtos.TransactionView;
import org.springframework.stereotype.Service;

import java.time.YearMonth;
import java.util.Set;
import java.util.UUID;

@Service
public class ManualTransactionService {
    private final TransactionRepository repository;
    private final TransactionQueryService transactions;
    private final CategoryRepository categories;
    private final SpendingService spending;
    private final IdempotencyService idempotency;

    public ManualTransactionService(TransactionRepository repository, TransactionQueryService transactions,
                                    CategoryRepository categories, SpendingService spending,
                                    IdempotencyService idempotency) {
        this.repository = repository;
        this.transactions = transactions;
        this.categories = categories;
        this.spending = spending;
        this.idempotency = idempotency;
    }

    public TransactionView create(UUID user, String key, CreateTransactionRequest request) {
        if (key == null || key.isBlank() || key.length() > 128) {
            throw ApiException.invalid("Idempotency-Key", "INVALID_IDEMPOTENCY_KEY",
                    "Для сохранения операции нужен ключ запроса длиной до 128 символов");
        }
        return idempotency.create(user, "CREATE_TRANSACTION", "transactions", key,
                request, TransactionView.class, () -> insert(user, request));
    }

    private TransactionView insert(UUID user, CreateTransactionRequest request) {
        if (request.date().getYear() < 1 || request.date().isAfter(spending.today())) {
            throw ApiException.violation("date", "INVALID_TRANSACTION_DATE", "Укажите дату не позже сегодняшней");
        }
        var category = request.categoryId();
        var month = YearMonth.from(request.date());
        if (request.type() == CreateTransactionRequest.Type.EXPENSE) {
            spending.lockMonth(user, month);
        }
        if (category != null && (request.type() != CreateTransactionRequest.Type.EXPENSE
                || !categories.lockAvailable(user, request.type().name(), Set.of(category)))) {
            throw ApiException.violation("categoryId", "CATEGORY_UNAVAILABLE", "Категория недоступна");
        }

        var before = category == null ? null : spending.read(user, month, Set.of(category));
        UUID id = UUID.randomUUID();
        repository.insertManual(user, id, spending.startOfDay(request.date()), request);
        if (before != null) {
            spending.finish(user, month, before);
        }
        return transactions.get(user, id);
    }
}
