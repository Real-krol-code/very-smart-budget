package org.example.auth.persistence;

import org.example.auth.domain.UserAccount;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public class UserRepository {

    private final JdbcTemplate jdbcTemplate;

    public UserRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public Optional<UserAccount> findByLogin(String login) {
        return jdbcTemplate.query("""
                SELECT id, email, password_hash, account_status
                FROM users
                WHERE LOWER(email) = LOWER(?)
                """,
                (rs, rowNum) -> new UserAccount(
                        rs.getObject("id", UUID.class),
                        rs.getString("email"),
                        rs.getString("password_hash"),
                        rs.getString("account_status")
                ),
                login
        ).stream().findFirst();
    }

    public boolean isActive(UUID userId) {
        return Boolean.TRUE.equals(jdbcTemplate.queryForObject("""
                SELECT EXISTS (
                    SELECT 1
                    FROM users
                    WHERE id = ?
                      AND account_status = 'ACTIVE'
                )
                """,
                Boolean.class,
                userId
        ));
    }

    public void updateLastLoginAt(UUID userId) {
        jdbcTemplate.update("""
                UPDATE users
                SET last_login_at = CURRENT_TIMESTAMP,
                    updated_at = CURRENT_TIMESTAMP
                WHERE id = ?
                """,
                userId
        );
    }

    public Optional<UUID> insertIfAbsent(String email, String passwordHash) {
        return jdbcTemplate.query("""
                INSERT INTO users (email, password_hash, account_status)
                VALUES (?, ?, 'ACTIVE')
                ON CONFLICT (LOWER(email)) DO NOTHING
                RETURNING id
                """,
                (rs, row) -> rs.getObject("id", UUID.class),
                email,
                passwordHash
        ).stream().findFirst();
    }
}
