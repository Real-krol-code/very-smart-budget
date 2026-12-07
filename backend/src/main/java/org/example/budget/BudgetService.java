package org.example.budget;

import org.example.budget.BudgetDtos.*;
import org.example.common.api.ApiException;
import org.example.common.application.BudgetVersionGuard;
import org.example.common.application.CommandResult;
import org.example.common.application.IdempotencyService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class BudgetService {

    private final JdbcClient jdbc;
    private final IdempotencyService idempotency;
    private final BudgetVersionGuard versions;
    private final BudgetLimits limits;
    private final ZoneId zone;
    private final JsonMapper json = JsonMapper.builder().build();

    public BudgetService(
            JdbcClient jdbc,
            IdempotencyService idempotency,
            BudgetVersionGuard versions,
            BudgetLimits limits,
            @Value("${app.time-zone:UTC}") String zone
    ) {
        this.jdbc = jdbc;
        this.idempotency = idempotency;
        this.versions = versions;
        this.limits = limits;
        this.zone = ZoneId.of(zone);
    }

    public List<Category> categories(UUID userId) {
        return jdbc.sql("""
                        SELECT id, name
                        FROM categories
                        WHERE is_active
                          AND category_type = 'EXPENSE'
                          AND (is_system OR user_id = :user)
                        ORDER BY name, id
                        """)
                .param("user", userId)
                .query((rs, row) -> new Category(
                        rs.getObject("id", UUID.class),
                        rs.getString("name")
                ))
                .list();
    }

    @Transactional
    public CommandResult create(
            UUID userId,
            Create request,
            String key,
            String requestJson
    ) {
        if (key == null || key.isBlank() || key.length() > 128) {
            throw new Problem(
                    400,
                    "Idempotency-Key",
                    "INVALID_IDEMPOTENCY_KEY",
                    "Нужен Idempotency-Key длиной от 1 до 128 символов"
            );
        }

        return idempotency.execute(
                userId,
                "CREATE_BUDGET",
                "budgets",
                key,
                requestJson,
                () -> {
                    YearMonth month = YearMonth.parse(request.month());

                    List<Allocation> allocations = BudgetCalculator.calculate(
                            request.plannedIncomeMinor(),
                            request.allocations()
                    );

                    Map<UUID, Category> categories =
                            lockCategories(userId, allocations);

                    UUID id = UUID.randomUUID();

                    int inserted = jdbc.sql("""
                                    INSERT INTO budgets (
                                        id,
                                        user_id,
                                        period_start,
                                        period_end,
                                        planned_income,
                                        total_expense_limit,
                                        currency_code,
                                        budget_status,
                                        version
                                    )
                                    VALUES (
                                        :id,
                                        :user,
                                        :start,
                                        :end,
                                        :income,
                                        :income,
                                        'RUB',
                                        'ACTIVE',
                                        1
                                    )
                                    ON CONFLICT (user_id, period_start) DO NOTHING
                                    """)
                            .param("id", id)
                            .param("user", userId)
                            .param("start", month.atDay(1))
                            .param("end", month.plusMonths(1).atDay(1))
                            .param("income", money(request.plannedIncomeMinor()))
                            .update();

                    if (inserted == 0) {
                        throw new ApiException(
                                HttpStatus.CONFLICT,
                                "BUDGET_ALREADY_EXISTS",
                                "Бюджет на этот месяц уже существует"
                        );
                    }

                    writeAllocations(id, allocations);

                    evaluate(
                            userId,
                            month,
                            List.of(),
                            allocations,
                            categories
                    );

                    Budget result = new Budget(
                            id,
                            month.toString(),
                            1,
                            "RUB",
                            request.plannedIncomeMinor(),
                            allocations
                    );

                    return new CommandResult(
                            201,
                            json.writeValueAsString(result)
                    );
                }
        );
    }

    @Transactional(
            readOnly = true,
            isolation = Isolation.REPEATABLE_READ
    )
    public Budget get(UUID userId, UUID budgetId) {
        Header header = header(userId, budgetId, false);

        return new Budget(
                budgetId,
                YearMonth.from(header.start()).toString(),
                header.version(),
                header.currency(),
                header.income().movePointRight(2).longValueExact(),
                allocations(budgetId)
        );
    }

    @Transactional
    public Budget update(
            UUID userId,
            UUID budgetId,
            Update request
    ) {
        Header header = header(userId, budgetId, true);

        if (header.version() != request.version()) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "VERSION_CONFLICT",
                    "Бюджет уже изменён. Обновите данные"
            );
        }

        YearMonth month = YearMonth.from(header.start());

        if (!month.equals(YearMonth.now(zone))) {
            throw new Problem(
                    422,
                    "month",
                    "BUDGET_MONTH_LOCKED",
                    "Изменять можно только бюджет текущего месяца"
            );
        }

        List<Allocation> next = BudgetCalculator.calculate(
                request.plannedIncomeMinor(),
                request.allocations()
        );

        Map<UUID, Category> categories = lockCategories(userId, next);
        List<Allocation> previous = allocations(budgetId);

        long version = versions.claim(
                userId,
                budgetId,
                request.version()
        );

        jdbc.sql("""
                        UPDATE budgets
                        SET planned_income = :income,
                            total_expense_limit = :income,
                            budget_status = 'ACTIVE',
                            updated_at = CURRENT_TIMESTAMP
                        WHERE id = :id
                          AND user_id = :user
                          AND version = :version
                        """)
                .param("income", money(request.plannedIncomeMinor()))
                .param("id", budgetId)
                .param("user", userId)
                .param("version", version)
                .update();

        jdbc.sql("""
                        DELETE FROM budget_category_allocations
                        WHERE budget_id = :id
                        """)
                .param("id", budgetId)
                .update();

        writeAllocations(budgetId, next);
        evaluate(userId, month, previous, next, categories);

        return new Budget(
                budgetId,
                month.toString(),
                version,
                "RUB",
                request.plannedIncomeMinor(),
                next
        );
    }

    private Header header(
            UUID userId,
            UUID budgetId,
            boolean lock
    ) {
        String sql = """
                SELECT period_start, planned_income, currency_code, version
                FROM budgets
                WHERE id = :id AND user_id = :user
                """;

        if (lock) {
            sql += " FOR UPDATE";
        }

        return jdbc.sql(sql)
                .param("id", budgetId)
                .param("user", userId)
                .query((rs, row) -> new Header(
                        rs.getObject("period_start", LocalDate.class),
                        rs.getBigDecimal("planned_income"),
                        rs.getString("currency_code"),
                        rs.getLong("version")
                ))
                .optional()
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND,
                        "NOT_FOUND",
                        "Бюджет не найден"
                ));
    }

    private List<Allocation> allocations(UUID budgetId) {
        return jdbc.sql("""
                        SELECT category_id,
                               allocation_percentage,
                               allocation_amount
                        FROM budget_category_allocations
                        WHERE budget_id = :id
                        ORDER BY category_id
                        """)
                .param("id", budgetId)
                .query((rs, row) -> new Allocation(
                        rs.getObject("category_id", UUID.class),
                        rs.getBigDecimal("allocation_percentage")
                                .movePointRight(2)
                                .intValueExact(),
                        rs.getBigDecimal("allocation_amount")
                                .movePointRight(2)
                                .longValueExact()
                ))
                .list();
    }

    private Map<UUID, Category> lockCategories(
            UUID userId,
            List<Allocation> allocations
    ) {
        Map<UUID, Category> result = new HashMap<>();

        for (Allocation allocation : allocations) {
            Category category = jdbc.sql("""
                            SELECT id, name
                            FROM categories
                            WHERE id = :id
                              AND is_active
                              AND category_type = 'EXPENSE'
                              AND (is_system OR user_id = :user)
                            FOR SHARE
                            """)
                    .param("id", allocation.categoryId())
                    .param("user", userId)
                    .query((rs, row) -> new Category(
                            rs.getObject("id", UUID.class),
                            rs.getString("name")
                    ))
                    .optional()
                    .orElseThrow(() -> new Problem(
                            422,
                            "allocations",
                            "CATEGORY_UNAVAILABLE",
                            "Категория недоступна для распределения бюджета"
                    ));

            result.put(category.id(), category);
        }

        return result;
    }

    private void writeAllocations(
            UUID budgetId,
            List<Allocation> allocations
    ) {
        for (Allocation allocation : allocations) {
            jdbc.sql("""
                            INSERT INTO budget_category_allocations (
                                budget_id,
                                category_id,
                                allocation_amount,
                                allocation_percentage
                            )
                            VALUES (
                                :budget,
                                :category,
                                :amount,
                                :percentage
                            )
                            """)
                    .param("budget", budgetId)
                    .param("category", allocation.categoryId())
                    .param("amount", money(allocation.limitMinor()))
                    .param(
                            "percentage",
                            BigDecimal.valueOf(
                                    allocation.shareBasisPoints(),
                                    2
                            )
                    )
                    .update();
        }
    }

    private void evaluate(
            UUID userId,
            YearMonth month,
            List<Allocation> previous,
            List<Allocation> next,
            Map<UUID, Category> categories
    ) {
        Map<UUID, BigDecimal> oldLimits = new HashMap<>();

        for (Allocation allocation : previous) {
            oldLimits.put(
                    allocation.categoryId(),
                    money(allocation.limitMinor())
            );
        }

        Map<UUID, BigDecimal> spent = new HashMap<>();

        jdbc.sql("""
                        SELECT category_id, SUM(amount) AS spent
                        FROM transactions
                        WHERE user_id = :user
                          AND occurred_at >= :start
                          AND occurred_at < :end
                          AND transaction_type = 'EXPENSE'
                          AND transaction_status = 'POSTED'
                          AND currency_code = 'RUB'
                          AND category_id IS NOT NULL
                        GROUP BY category_id
                        """)
                .param("user", userId)
                .param(
                        "start",
                        month.atDay(1)
                                .atStartOfDay(zone)
                                .toOffsetDateTime()
                )
                .param(
                        "end",
                        month.plusMonths(1)
                                .atDay(1)
                                .atStartOfDay(zone)
                                .toOffsetDateTime()
                )
                .query((rs, row) -> Map.entry(
                        rs.getObject("category_id", UUID.class),
                        rs.getBigDecimal("spent")
                ))
                .list()
                .forEach(entry -> spent.put(
                        entry.getKey(),
                        entry.getValue()
                ));

        for (Allocation allocation : next) {
            UUID categoryId = allocation.categoryId();

            BigDecimal amount = spent.getOrDefault(
                    categoryId,
                    BigDecimal.ZERO
            );

            limits.evaluate(new BudgetLimits.Change(
                    userId,
                    month,
                    categories.get(categoryId),
                    new BudgetLimits.Usage(
                            amount,
                            oldLimits.get(categoryId)
                    ),
                    new BudgetLimits.Usage(
                            amount,
                            money(allocation.limitMinor())
                    )
            ));
        }
    }

    private static BigDecimal money(long minor) {
        return BigDecimal.valueOf(minor, 2);
    }

    private record Header(
            LocalDate start,
            BigDecimal income,
            String currency,
            long version
    ) {
    }
}