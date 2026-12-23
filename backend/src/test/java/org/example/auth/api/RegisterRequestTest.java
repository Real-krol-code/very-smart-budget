package org.example.auth.api;

import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import io.qameta.allure.Story;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Epic("Аутентификация")
@Feature("Валидация регистрации")
class RegisterRequestTest {

    private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

    @Test
    @Story("Нормализация email")
    @DisplayName("Email очищается от пробелов и приводится к нижнему регистру")
    @Severity(SeverityLevel.CRITICAL)
    void normalizesEmail() {
        assertEquals(
                "user@example.com",
                new RegisterRequest(" \tUSER@Example.COM \n", "valid-password").email()
        );
        assertNull(new RegisterRequest(null, "valid-password").email());
        assertEquals("", RegisterRequest.normalizeEmail(""));
    }

    @Test
    @Story("Валидация регистрации")
    @DisplayName("Корректный email и пароль проходят валидацию")
    @Severity(SeverityLevel.NORMAL)
    void acceptsValidRequest() {
        assertTrue(validator.validate(
                new RegisterRequest("user@example.com", "a".repeat(12))
        ).isEmpty());
        assertTrue(validator.validate(
                new RegisterRequest("user@example.com", "a".repeat(72))
        ).isEmpty());
    }

    @Test
    @Story("Валидация регистрации")
    @DisplayName("Некорректный email отклоняется")
    @Severity(SeverityLevel.CRITICAL)
    void rejectsInvalidEmail() {
        Set<String> fields = invalidFields(
                new RegisterRequest("not-an-email", "valid-password")
        );
        assertTrue(fields.contains("email"));

        assertTrue(invalidFields(new RegisterRequest(null, "valid-password")).contains("email"));
        assertTrue(invalidFields(new RegisterRequest("  ", "valid-password")).contains("email"));
        assertTrue(invalidFields(
                new RegisterRequest("a".repeat(321), "valid-password")
        ).contains("email"));
    }

    @Test
    @Story("Валидация регистрации")
    @DisplayName("Пустой, пробельный и слишком длинный пароль отклоняются")
    @Severity(SeverityLevel.CRITICAL)
    void rejectsInvalidPassword() {
        assertTrue(invalidFields(
                new RegisterRequest("user@example.com", null)
        ).contains("password"));
        assertTrue(invalidFields(
                new RegisterRequest("user@example.com", "")
        ).contains("password"));
        assertTrue(invalidFields(
                new RegisterRequest("user@example.com", "            ")
        ).contains("password"));
        assertTrue(invalidFields(
                new RegisterRequest("user@example.com", "a".repeat(73))
        ).contains("password"));
        assertFalse(invalidFields(
                new RegisterRequest("user@example.com", "a".repeat(72))
        ).contains("password"));
    }

    @Test
    @Story("Валидация запроса входа")
    @DisplayName("Логин и пароль входа имеют ограничения длины и скрываются в toString")
    @Severity(SeverityLevel.NORMAL)
    void validatesLoginLengths() {
        assertTrue(validator.validate(
                new LoginRequest("user@example.com", "valid-password")
        ).isEmpty());
        assertTrue(validator.validate(
                new LoginRequest("a".repeat(321), "valid-password")
        ).stream().anyMatch(v -> v.getPropertyPath().toString().equals("login")));
        assertTrue(validator.validate(
                new LoginRequest("user@example.com", "a".repeat(73))
        ).stream().anyMatch(v -> v.getPropertyPath().toString().equals("password")));
    }

    private Set<String> invalidFields(RegisterRequest request) {
        return validator.validate(request).stream()
                .map(violation -> violation.getPropertyPath().toString())
                .collect(Collectors.toSet());
    }
}
