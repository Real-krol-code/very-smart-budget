package org.example.auth.persistence;

import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import io.qameta.allure.Story;
import org.example.auth.domain.UserAccount;
import org.example.support.PostgresIntegrationTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("integration")
@Epic("Аутентификация")
@Feature("Хранение пользователей")
class UserRepositoryIntegrationTest extends PostgresIntegrationTest {

    @Autowired
    private UserRepository userRepository;

    @Test
    @Story("Поиск пользователя по логину")
    @DisplayName("Поиск по email не зависит от регистра")
    @Severity(SeverityLevel.CRITICAL)
    void findsUserByLoginIgnoringCase() {
        String email = uniqueEmail();
        insertUser(email);

        Optional<UserAccount> found =
                userRepository.findByLogin(email.toUpperCase());

        assertTrue(found.isPresent());
        assertEquals(email, found.get().email());
        assertEquals("ACTIVE", found.get().accountStatus());
        assertNotNull(found.get().id());
    }

    @Test
    @Story("Поиск пользователя по логину")
    @DisplayName("Неизвестный логин возвращает пустой результат")
    @Severity(SeverityLevel.NORMAL)
    void returnsEmptyForUnknownLogin() {
        assertTrue(userRepository.findByLogin(uniqueEmail()).isEmpty());
    }

    @Test
    @Story("Повторная регистрация")
    @DisplayName("insertIfAbsent не создаёт дубликат email в другом регистре")
    @Severity(SeverityLevel.CRITICAL)
    void insertsUserOnlyOnce() {
        String email = uniqueEmail();
        userRepository.insertIfAbsent(email, "$2a$04$first");
        userRepository.insertIfAbsent(email.toUpperCase(), "$2a$04$second");

        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM users WHERE LOWER(email) = LOWER(?)",
                Integer.class,
                email
        );
        assertEquals(1, count);
        assertEquals(
                "$2a$04$first",
                userRepository.findByLogin(email).orElseThrow().passwordHash()
        );
    }

    @Test
    @Story("Статус учётной записи")
    @DisplayName("isActive учитывает статус BLOCKED")
    @Severity(SeverityLevel.CRITICAL)
    void isActiveReflectsAccountStatus() {
        String email = uniqueEmail();
        var userId = insertUser(email);

        assertTrue(userRepository.isActive(userId));

        jdbc.update("UPDATE users SET account_status = 'BLOCKED' WHERE id = ?", userId);

        assertFalse(userRepository.isActive(userId));
    }

    @Test
    @Story("Вход в систему")
    @DisplayName("updateLastLoginAt фиксирует время последнего входа")
    @Severity(SeverityLevel.NORMAL)
    void updatesLastLoginAt() {
        var userId = insertUser(uniqueEmail());

        userRepository.updateLastLoginAt(userId);

        assertNotNull(jdbc.queryForObject(
                "SELECT last_login_at FROM users WHERE id = ?",
                java.sql.Timestamp.class,
                userId
        ));
    }

    private static String uniqueEmail() {
        return "user-" + java.util.UUID.randomUUID() + "@example.com";
    }
}
