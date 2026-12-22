package org.example.transaction;

import org.example.budget.CategoryRepository;
import org.example.budget.OperationClassifier;
import org.example.budget.spending.SpendingService;
import org.example.common.api.ApiException;
import org.example.transaction.api.TransactionDtos.CategoryChange;
import org.example.transaction.api.TransactionDtos.Operation;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Service
public class CategoryAssignmentService {
    private final CategoryRepository categories;
    private final TransactionRepository repository;
    private final TransactionQueryService transactions;
    private final SpendingService spending;
    private final OperationClassifier classifier;

    public CategoryAssignmentService(CategoryRepository categories, TransactionRepository repository,
                                     TransactionQueryService transactions,
                                     SpendingService spending, OperationClassifier classifier) {
        this.categories = categories;
        this.repository = repository;
        this.transactions = transactions;
        this.spending = spending;
        this.classifier = classifier;
    }

    @Transactional
    public CategoryChange manual(UUID user, UUID transaction, UUID category, long version) {
        var current = transactions.lock(user, transaction);
        if (current.version() != version) {
            throw new ApiException(HttpStatus.CONFLICT, "VERSION_CONFLICT",
                    "Операция уже изменена. Обновите данные");
        }
        if (category.equals(current.categoryId())) {
            return new CategoryChange(Operation.from(current), List.of());
        }

        var month = spending.monthOf(current.occurredAt());
        spending.lockMonth(user, month);
        if (!categories.lockAvailable(user, current.type(), Set.of(category))) {
            throw ApiException.violation("categoryId",
                    "CATEGORY_UNAVAILABLE", "Категория недоступна");
        }

        Set<UUID> affected = new LinkedHashSet<>();
        if (current.categoryId() != null) {
            affected.add(current.categoryId());
        }
        affected.add(category);
        var before = spending.read(user, month, affected);

        repository.changeCategory(user, transaction, category, version);

        var changes = spending.finish(user, month, before);
        return new CategoryChange(Operation.from(transactions.get(user, transaction)), changes);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public OperationClassifier.Status automatic(UUID user, UUID transaction, long importedVersion) {
        var current = transactions.lock(user, transaction);
        if (current.version() != importedVersion || current.categoryId() != null
                || !"NONE".equals(current.classificationMethod())) {
            return OperationClassifier.Status.NO_MATCH;
        }
        var result = classifier.classify(user, current.type(), current.merchantName(),
                current.mcc(), current.description());
        if (result.status() != OperationClassifier.Status.MATCHED) {
            return result.status();
        }

        var month = spending.monthOf(current.occurredAt());
        spending.lockMonth(user, month);
        var before = spending.read(user, month, Set.of(result.categoryId()));
        if (!repository.classify(user, current, result.categoryId(), result.ruleId())) {
            return OperationClassifier.Status.NO_MATCH;
        }
        spending.finish(user, month, before);
        return OperationClassifier.Status.MATCHED;
    }
}
