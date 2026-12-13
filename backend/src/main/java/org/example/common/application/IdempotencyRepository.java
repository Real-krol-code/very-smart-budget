package org.example.common.application;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public class IdempotencyRepository {
    record SavedResult(String requestHash, CommandResult result) {}

    private final JdbcTemplate jdbcTemplate;

    public IdempotencyRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    String normalize(String requestJson) {
        return jdbcTemplate.queryForObject(
                "SELECT CAST(? AS JSONB)::TEXT",
                String.class,
                requestJson
        );
    }

    Optional<SavedResult> lockAndFind(UUID userId, String operation, String resourceId, String key) {
        jdbcTemplate.query("""
                SELECT pg_advisory_xact_lock(
                    hashtextextended(
                        jsonb_build_array(
                            CAST(? AS UUID),
                            CAST(? AS TEXT),
                            CAST(? AS TEXT),
                            CAST(? AS TEXT)
                        )::TEXT,
                        0
                    )
                )
                """,
                rs -> {
                },
                userId,
                operation,
                resourceId,
                key
        );

        return jdbcTemplate.query("""
                SELECT request_hash, response_status, response_body::TEXT
                FROM idempotency_records
                WHERE user_id = ?
                  AND operation = ?
                  AND resource_id = ?
                  AND idempotency_key = ?
                  AND expires_at > clock_timestamp()
                """,
                (rs, rowNum) -> new SavedResult(
                        rs.getString("request_hash"),
                        new CommandResult(
                                rs.getInt("response_status"),
                                rs.getString("response_body")
                        )
                ),
                userId,
                operation,
                resourceId,
                key
        ).stream().findFirst();
    }

    void save(UUID userId, String operation, String resourceId, String key, String requestHash,
              CommandResult result) {
        jdbcTemplate.update("""
                DELETE FROM idempotency_records
                WHERE user_id = ?
                  AND operation = ?
                  AND resource_id = ?
                  AND idempotency_key = ?
                  AND expires_at <= clock_timestamp()
                """,
                userId,
                operation,
                resourceId,
                key
        );

        jdbcTemplate.update("""
                INSERT INTO idempotency_records (
                    user_id,
                    operation,
                    resource_id,
                    idempotency_key,
                    request_hash,
                    response_status,
                    response_body,
                    created_at,
                    expires_at
                )
                VALUES (
                    ?, ?, ?, ?, ?, ?, CAST(? AS JSONB),
                    clock_timestamp(),
                    clock_timestamp() + INTERVAL '24 hours'
                )
                """,
                userId,
                operation,
                resourceId,
                key,
                requestHash,
                result.status(),
                result.body()
        );
    }
}
