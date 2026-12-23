package org.example.goal;

import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class GoalRepository {
    record GoalRow(UUID id, String name, BigDecimal target, LocalDate deadline, BigDecimal saved) {}
    record SavedResponse(String hash, String body) {}

    private static final String SELECT_GOAL = """
            SELECT id, name, target_amount, target_date, saved_amount
            FROM savings_goals
            WHERE user_id = :user
            """;

    private static final RowMapper<GoalRow> MAPPER = (rs, row) -> new GoalRow(
            rs.getObject("id", UUID.class),
            rs.getString("name"),
            rs.getBigDecimal("target_amount"),
            rs.getObject("target_date", LocalDate.class),
            rs.getBigDecimal("saved_amount")
    );

    private final JdbcClient jdbc;

    public GoalRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    void insert(UUID userId, GoalRow goal) {
        jdbc.sql("""
                INSERT INTO savings_goals
                    (id, user_id, name, target_amount, currency_code, target_date, saved_amount)
                VALUES (:id, :user, :name, :target, 'RUB', :deadline, :saved)
                """)
                .param("id", goal.id())
                .param("user", userId)
                .param("name", goal.name())
                .param("target", goal.target())
                .param("deadline", goal.deadline())
                .param("saved", goal.saved())
                .update();
    }

    Optional<GoalRow> find(UUID userId, UUID goalId, boolean lock) {
        String sql = SELECT_GOAL + " AND id = :id";
        return jdbc.sql(lock ? sql + " FOR UPDATE" : sql)
                .param("user", userId)
                .param("id", goalId)
                .query(MAPPER)
                .optional();
    }

    List<GoalRow> list(UUID userId) {
        return jdbc.sql(SELECT_GOAL + " ORDER BY created_at DESC, id DESC")
                .param("user", userId)
                .query(MAPPER)
                .list();
    }

    OffsetDateTime insertContribution(UUID userId, UUID goalId, UUID contributionId, BigDecimal amount) {
        return jdbc.sql("""
                INSERT INTO savings_goal_contributions (id, savings_goal_id, user_id, amount)
                VALUES (:id, :goal, :user, :amount)
                RETURNING contributed_at
                """)
                .param("id", contributionId)
                .param("goal", goalId)
                .param("user", userId)
                .param("amount", amount)
                .query(OffsetDateTime.class)
                .single();
    }

    void updateProgress(UUID userId, UUID goalId, BigDecimal saved, String status) {
        jdbc.sql("""
                UPDATE savings_goals
                SET saved_amount = :saved, goal_status = :status, updated_at = CURRENT_TIMESTAMP
                WHERE id = :id AND user_id = :user
                """)
                .param("saved", saved)
                .param("status", status)
                .param("id", goalId)
                .param("user", userId)
                .update();
    }

    Optional<SavedResponse> findResponse(UUID userId, String operation, String resourceId, String key) {
        return jdbc.sql("""
                SELECT request_hash, response_body::text AS body
                FROM idempotency_records
                WHERE user_id = :user AND operation = :operation
                  AND resource_id = :resource AND idempotency_key = :key
                  AND expires_at > CURRENT_TIMESTAMP
                """)
                .param("user", userId)
                .param("operation", operation)
                .param("resource", resourceId)
                .param("key", key)
                .query((rs, row) -> new SavedResponse(rs.getString("request_hash"), rs.getString("body")))
                .optional();
    }

    void saveResponse(UUID userId, String operation, String resourceId, String key, String hash, String body) {
        jdbc.sql("""
                INSERT INTO idempotency_records
                    (user_id, operation, resource_id, idempotency_key, request_hash,
                     response_status, response_body, expires_at)
                VALUES (:user, :operation, :resource, :key, :hash,
                        201, CAST(:body AS jsonb), CURRENT_TIMESTAMP + INTERVAL '24 hours')
                """)
                .param("user", userId)
                .param("operation", operation)
                .param("resource", resourceId)
                .param("key", key)
                .param("hash", hash)
                .param("body", body)
                .update();
    }
}
