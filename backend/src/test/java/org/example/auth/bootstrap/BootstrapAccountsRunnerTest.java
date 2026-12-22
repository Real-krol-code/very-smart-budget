package org.example.auth.bootstrap;

import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import io.qameta.allure.Story;
import org.example.auth.persistence.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.ApplicationArguments;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Epic("Аутентификация")
@Feature("Начальные учётные записи")
class BootstrapAccountsRunnerTest {

    private UserRepository repository;
    private PasswordEncoder passwordEncoder;
    private ApplicationArguments arguments;

    @BeforeEach
    void setUp() {
        repository = mock(UserRepository.class);
        passwordEncoder = mock(PasswordEncoder.class);
        arguments = mock(ApplicationArguments.class);
    }

    @Test
    @Story("Начальные учётные записи")
    @DisplayName("Пустые email и пароль — начальные данные не создаются")
    @Severity(SeverityLevel.NORMAL)
    void skipsWhenBothCredentialsAreBlank() {
        runner("  ", "  ").run(arguments);

        verifyNoInteractions(repository, passwordEncoder);
    }

    @Test
    @Story("Начальные учётные записи")
    @DisplayName("Задан только email — запуск завершается ошибкой")
    @Severity(SeverityLevel.NORMAL)
    void failsWhenPasswordIsMissing() {
        IllegalStateException exception = assertThrows(
                IllegalStateException.class,
                () -> runner("user@example.com", " ").run(arguments)
        );

        assertTrue(exception.getMessage().contains("email и пароль"));
        verifyNoInteractions(repository, passwordEncoder);
    }

    @Test
    @Story("Начальные учётные записи")
    @DisplayName("Задан только пароль — запуск завершается ошибкой")
    @Severity(SeverityLevel.NORMAL)
    void failsWhenEmailIsMissing() {
        assertThrows(
                IllegalStateException.class,
                () -> runner(" ", "correct-password").run(arguments)
        );

        verifyNoInteractions(repository, passwordEncoder);
    }

    @Test
    @Story("Начальные учётные записи")
    @DisplayName("Пароль короче 12 символов отклоняется")
    @Severity(SeverityLevel.NORMAL)
    void rejectsShortPassword() {
        IllegalStateException exception = assertThrows(
                IllegalStateException.class,
                () -> runner("user@example.com", "short").run(arguments)
        );

        assertTrue(exception.getMessage().contains("12 символов"));
        verify(repository, never()).insertIfAbsent(org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyString());
    }

    @Test
    @Story("Начальные учётные записи")
    @DisplayName("Пароль короче 12 символов в кодовых точках отклоняется, даже если UTF-16 длина больше")
    @Severity(SeverityLevel.NORMAL)
    void rejectsShortPasswordMeasuredInCodePoints() {
        IllegalStateException exception = assertThrows(
                IllegalStateException.class,
                () -> runner("user@example.com", "😀".repeat(6)).run(arguments)
        );

        assertTrue(exception.getMessage().contains("12 символов"));
        verifyNoInteractions(repository);
    }

    @Test
    @Story("Начальные учётные записи")
    @DisplayName("Пароль длиннее 72 байт отклоняется даже при достаточной длине символов")
    @Severity(SeverityLevel.NORMAL)
    void rejectsPasswordLongerThanBcryptByteLimit() {
        IllegalStateException exception = assertThrows(
                IllegalStateException.class,
                () -> runner("user@example.com", "я".repeat(37)).run(arguments)
        );

        assertTrue(exception.getMessage().contains("72 байт"));
        verifyNoInteractions(repository);
    }

    @Test
    @Story("Начальные учётные записи")
    @DisplayName("Валидные учётные данные нормализуют email и сохраняют хеш пароля")
    @Severity(SeverityLevel.CRITICAL)
    void insertsNormalizedEmailWithEncodedPassword() {
        when(passwordEncoder.encode("correct-password")).thenReturn("hashed-password");
        ApplicationArguments args = arguments;

        runner("  USER@Example.COM  ", "correct-password").run(args);

        verify(repository).insertIfAbsent("user@example.com", "hashed-password");
    }

    @Test
    @Story("Начальные учётные записи")
    @DisplayName("Пароль ровно 72 байта допустим")
    @Severity(SeverityLevel.CRITICAL)
    void acceptsPasswordAtByteLimit() {
        String password = "a".repeat(72);
        when(passwordEncoder.encode(password)).thenReturn("hashed-password");

        runner("user@example.com", password).run(arguments);

        verify(repository).insertIfAbsent("user@example.com", "hashed-password");
    }

    private BootstrapAccountsRunner runner(String email, String password) {
        return new BootstrapAccountsRunner(repository, passwordEncoder, email, password);
    }
}
