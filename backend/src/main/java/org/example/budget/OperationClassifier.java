package org.example.budget;

import org.example.budget.CategoryRepository.Rule;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;
import java.util.Set;
import java.util.UUID;

@Service
public class OperationClassifier {
    public enum Status { MATCHED, NO_MATCH, CATEGORY_UNAVAILABLE }

    public record Result(Status status, UUID ruleId, UUID categoryId) {}

    private final CategoryRepository categories;

    public OperationClassifier(CategoryRepository categories) {
        this.categories = categories;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public Result classify(UUID user, String type, String merchant, String mcc, String description) {
        String shop = normalize(merchant);
        String code = normalize(mcc);
        String text = normalize(description);
        for (Rule rule : categories.activeRules(user, type)) {
            String value = normalize(rule.value());
            if (value.isEmpty()) {
                continue;
            }
            boolean matches = switch (rule.type()) {
                case "MERCHANT_EQUALS" -> shop.equals(value);
                case "MCC_EQUALS" -> code.equals(value);
                case "DESCRIPTION_CONTAINS" -> text.contains(value);
                default -> false;
            };
            if (matches) {
                boolean available = categories.lockAvailable(user, type, Set.of(rule.categoryId()));
                return new Result(available ? Status.MATCHED : Status.CATEGORY_UNAVAILABLE,
                        rule.id(), rule.categoryId());
            }
        }
        return new Result(Status.NO_MATCH, null, null);
    }

    private static String normalize(String value) {
        return value == null ? "" : value.strip().toLowerCase(Locale.ROOT);
    }
}
