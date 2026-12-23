package org.example.budget.spending;

import org.example.budget.domain.Category;
import org.example.budget.spending.BudgetLimitService.Change;
import org.example.budget.spending.BudgetLimitService.Usage;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Service
public class SpendingService {
    public record CategoryUsage(UUID categoryId, long spentMinor, long limitMinor,
                                long remainingMinor, Long usedBasisPoints) {}

    public record Snapshot(Category category, Usage usage) {
        public CategoryUsage view() {
            BigDecimal limit = usage.limitAmount();
            BigDecimal spent = usage.spentAmount();
            long amount = minor(spent);
            long allocated = limit == null ? 0 : minor(limit);
            Long used = allocated == 0 ? null : spent.movePointRight(4)
                    .divide(limit, 0, RoundingMode.DOWN).longValueExact();
            return new CategoryUsage(category.id(), amount, allocated, allocated - amount, used);
        }
    }

    private final SpendingRepository repository;
    private final BudgetLimitService limits;
    private final ZoneId zone;

    public SpendingService(SpendingRepository repository, BudgetLimitService limits,
                           @Value("${app.time-zone:UTC}") String zone) {
        this.repository = repository;
        this.limits = limits;
        this.zone = ZoneId.of(zone);
    }

    public YearMonth currentMonth() {
        return YearMonth.now(zone);
    }

    public YearMonth monthOf(OffsetDateTime time) {
        return YearMonth.from(time.atZoneSameInstant(zone));
    }

    public LocalDate today() {
        return LocalDate.now(zone);
    }

    public OffsetDateTime start(YearMonth month) {
        return startOfDay(month.atDay(1));
    }

    public OffsetDateTime startOfDay(LocalDate date) {
        return date.atStartOfDay(zone).toOffsetDateTime();
    }

    public static long minor(BigDecimal amount) {
        return amount.movePointRight(2).setScale(0, RoundingMode.HALF_UP).longValueExact();
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void lockMonth(UUID user, YearMonth month) {
        repository.lockMonth(user, month);
    }

    public Map<UUID, Snapshot> read(UUID user, YearMonth month, Set<UUID> ids) {
        return repository.read(user, month, ids, start(month), start(month.plusMonths(1)));
    }

    public BigDecimal uncategorized(UUID user, YearMonth month) {
        return repository.uncategorized(user, start(month), start(month.plusMonths(1)));
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public List<CategoryUsage> finish(UUID user, YearMonth month, Map<UUID, Snapshot> before) {
        var after = read(user, month, before.keySet());
        for (var entry : after.entrySet()) {
            Snapshot current = entry.getValue();
            limits.evaluate(new Change(user, month, current.category(),
                    before.get(entry.getKey()).usage(), current.usage()));
        }
        return after.values().stream().map(Snapshot::view).toList();
    }
}
