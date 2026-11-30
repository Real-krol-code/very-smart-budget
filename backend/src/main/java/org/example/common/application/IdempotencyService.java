package org.example.common.application;

import org.example.common.api.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.UUID;
import java.util.function.Supplier;

@Service
public class IdempotencyService {

    private final JdbcTemplate jdbcTemplate;

    public IdempotencyService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Transactional
    public CommandResult execute(
            UUID userId,
            String operation,
            String resourceId,
            String key,
            String requestJson,
            Supplier<CommandResult> command
    ) {
        if (key == null || key.isBlank() || key.length() > 200) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_REQUEST",
                    "Нужен Idempotency-Key длиной от 1 до 200 символов"
            );
        }

        String normalizedRequest = jdbcTemplate.queryForObject(
                "SELECT CAST(? AS JSONB)::TEXT",
                String.class,
                requestJson
        );

        String requestHash = hash(normalizedRequest);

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

        var saved = jdbcTemplate.query("""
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

        if (saved.isPresent()) {
            if (!saved.get().requestHash().equals(requestHash)) {
                throw new ApiException(
                        HttpStatus.CONFLICT,
                        "IDEMPOTENCY_CONFLICT",
                        "Этот ключ уже использован с другим запросом"
                );
            }

            return saved.get().result();
        }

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

        CommandResult result = command.get();

        if (result == null || result.status() < 200 || result.status() > 299) {
            throw new IllegalStateException(
                    "Команда должна вернуть успешный результат"
            );
        }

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

        return result;
    }

    private String hash(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8));

            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }

    private record SavedResult(
            String requestHash,
            CommandResult result
    ) {
    }
}