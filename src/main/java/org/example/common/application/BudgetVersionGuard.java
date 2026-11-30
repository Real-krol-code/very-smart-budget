package org.example.common.application;

import org.example.common.api.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
public class BudgetVersionGuard {

    private final JdbcTemplate jdbcTemplate;

    public BudgetVersionGuard(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public long claim(
            UUID userId,
            UUID budgetId,
            long expectedVersion
    ) {
        var versions = jdbcTemplate.query("""
                UPDATE budgets
                SET version = version + 1,
                    updated_at = CURRENT_TIMESTAMP
                WHERE id = ?
                  AND user_id = ?
                  AND version = ?
                RETURNING version
                """,
                (rs, rowNum) -> rs.getLong("version"),
                budgetId,
                userId,
                expectedVersion
        );

        if (!versions.isEmpty()) {
            return versions.getFirst();
        }

        boolean exists = Boolean.TRUE.equals(jdbcTemplate.queryForObject("""
                SELECT EXISTS (
                    SELECT 1
                    FROM budgets
                    WHERE id = ?
                      AND user_id = ?
                )
                """,
                Boolean.class,
                budgetId,
                userId
        ));

        if (!exists) {
            throw new ApiException(
                    HttpStatus.NOT_FOUND,
                    "NOT_FOUND",
                    "Бюджет не найден"
            );
        }

        throw new ApiException(
                HttpStatus.CONFLICT,
                "VERSION_CONFLICT",
                "Бюджет уже изменён. Обновите данные"
        );
    }
}