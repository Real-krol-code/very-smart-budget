package org.example.budget;

import org.example.budget.domain.Allocation;
import org.example.budget.domain.Budget;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class BudgetRepository {
    record Header(LocalDate start, BigDecimal income, String currency, long version) {}

    private final JdbcClient jdbc;

    public BudgetRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    Optional<UUID> findId(UUID user, YearMonth month) {
        return jdbc.sql("SELECT id FROM budgets WHERE user_id = :user AND period_start = :start")
                .param("user", user).param("start", month.atDay(1)).query(UUID.class).optional();
    }

    Optional<Header> findHeader(UUID user, UUID id, boolean lock) {
        String sql = """
                SELECT period_start, planned_income, currency_code, version
                FROM budgets WHERE id = :id AND user_id = :user
                """;
        return jdbc.sql(lock ? sql + " FOR UPDATE" : sql)
                .param("id", id).param("user", user)
                .query((rs, row) -> new Header(rs.getObject("period_start", LocalDate.class),
                        rs.getBigDecimal("planned_income"), rs.getString("currency_code"),
                        rs.getLong("version"))).optional();
    }

    boolean insert(UUID user, Budget budget) {
        var start = YearMonth.parse(budget.month()).atDay(1);
        return jdbc.sql("""
                INSERT INTO budgets (id, user_id, period_start, period_end, planned_income,
                                     total_expense_limit, currency_code, budget_status, version)
                VALUES (:id, :user, :start, :end, :income, :income, :currency, 'ACTIVE', :version)
                ON CONFLICT (user_id, period_start) DO NOTHING
                """).param("id", budget.id()).param("user", user)
                .param("start", start).param("end", start.plusMonths(1))
                .param("income", money(budget.plannedIncomeMinor()))
                .param("currency", budget.currency()).param("version", budget.version()).update() == 1;
    }

    Optional<Long> updateIncome(UUID user, UUID id, long version, long income) {
        return jdbc.sql("""
                UPDATE budgets SET planned_income = :income, total_expense_limit = :income,
                    budget_status = 'ACTIVE', version = version + 1, updated_at = CURRENT_TIMESTAMP
                WHERE id = :id AND user_id = :user AND version = :version
                RETURNING version
                """).param("income", money(income)).param("id", id)
                .param("user", user).param("version", version).query(Long.class).optional();
    }

    List<Allocation> allocations(UUID id) {
        return jdbc.sql("""
                SELECT category_id, allocation_percentage, allocation_amount
                FROM budget_category_allocations WHERE budget_id = :id ORDER BY category_id
                """).param("id", id)
                .query((rs, row) -> new Allocation(rs.getObject("category_id", UUID.class),
                        rs.getBigDecimal("allocation_percentage").movePointRight(2).intValueExact(),
                        rs.getBigDecimal("allocation_amount").movePointRight(2).longValueExact())).list();
    }

    void deleteAllocations(UUID id) {
        jdbc.sql("DELETE FROM budget_category_allocations WHERE budget_id = :id")
                .param("id", id).update();
    }

    void insertAllocations(UUID id, List<Allocation> allocations) {
        for (var item : allocations) {
            jdbc.sql("""
                    INSERT INTO budget_category_allocations
                        (budget_id, category_id, allocation_amount, allocation_percentage)
                    VALUES (:budget, :category, :amount, :percentage)
                    """).param("budget", id).param("category", item.categoryId())
                    .param("amount", money(item.limitMinor()))
                    .param("percentage", BigDecimal.valueOf(item.shareBasisPoints(), 2)).update();
        }
    }

    private static BigDecimal money(long minor) {
        return BigDecimal.valueOf(minor, 2);
    }
}
