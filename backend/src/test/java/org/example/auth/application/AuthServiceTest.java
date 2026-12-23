package org.example.auth.application;

import io.jsonwebtoken.JwtException;
import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import io.qameta.allure.Story;
import org.example.auth.api.LoginRequest;
import org.example.auth.api.RegisterRequest;
import org.example.auth.domain.Actor;
import org.example.auth.domain.UserAccount;
import org.example.auth.persistence.UserRepository;
import org.example.auth.security.JwtService;
import org.example.budget.CategoryRepository;
import org.example.common.api.ApiException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@Epic("Аутентификация")
@Feature("Вход в систему")
class AuthServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private CategoryRepository categories;

    @Mock
    private JwtService jwtService;

    private BCryptPasswordEncoder passwordEncoder;
    private AuthService authService;
    private UUID userId;

    @BeforeEach
    void setUp() {
        passwordEncoder = new BCryptPasswordEncoder(4);
        authService = new AuthService(
                userRepository,
                categories,
                passwordEncoder,
                jwtService
        );
        userId = UUID.randomUUID();
    }

    @Test
    @Story("Регистрация")
    @DisplayName("Регистрация сохраняет хеш пароля и возвращает сессию")
    @Severity(SeverityLevel.CRITICAL)
    void createsAccountWithNormalizedEmail() {
        String password = "я".repeat(36);
        when(userRepository.insertIfAbsent(eq("user@example.com"), anyString()))
                .thenReturn(Optional.of(userId));
        when(jwtService.generateAccessToken(userId)).thenReturn("new-token");
        when(jwtService.getExpirationSeconds()).thenReturn(900L);

        var response = authService.register(new RegisterRequest(" USER@Example.COM ", password));

        assertEquals("new-token", response.accessToken());
        assertEquals(900, response.expiresInSeconds());
        verify(userRepository).insertIfAbsent(eq("user@example.com"),
                argThat(hash -> passwordEncoder.matches(password, hash)));
        verify(categories).createStarterCategories(userId);
        verify(userRepository).updateLastLoginAt(userId);
    }

    @Test
    @Story("Регистрация")
    @DisplayName("Занятая почта не даёт доступ к существующему аккаунту")
    @Severity(SeverityLevel.CRITICAL)
    void duplicateEmailDoesNotStartSession() {
        when(userRepository.insertIfAbsent(eq("user@example.com"), anyString())).thenReturn(Optional.empty());
        var error = assertThrows(ApiException.class, () ->
                authService.register(new RegisterRequest("user@example.com", "valid-password")));
        assertEquals(409, error.status().value());
        assertEquals("EMAIL_ALREADY_EXISTS", error.code());
        verifyNoInteractions(categories, jwtService);
    }

    @Test
    @Story("Регистрация")
    @DisplayName("Проверяются и длина пароля в символах, и размер в байтах")
    @Severity(SeverityLevel.CRITICAL)
    void rejectsShortAndOversizedPasswords() {
        for (String password : new String[]{
                "a".repeat(11),
                "a".repeat(73),
                "я".repeat(37),
                "😀".repeat(8),
                "😀".repeat(19),
                "",
                "            "
        }) {
            var error = assertThrows(ApiException.class, () ->
                    authService.register(new RegisterRequest("user@example.com", password)));
            assertEquals(400, error.status().value());
        }
        verifyNoInteractions(userRepository, categories, jwtService);
    }

    @Test
    @Story("Регистрация")
    @DisplayName("Пустой запрос и отсутствующие email или пароль отклоняются без обращения к БД")
    @Severity(SeverityLevel.NORMAL)
    void rejectsMissingRegistrationFields() {
        assertThrows(ApiException.class, () -> authService.register(null));
        assertThrows(ApiException.class, () ->
                authService.register(new RegisterRequest(null, "valid-password")));
        assertThrows(ApiException.class, () ->
                authService.register(new RegisterRequest("  ", "valid-password")));
        assertThrows(ApiException.class, () ->
                authService.register(new RegisterRequest("user@example.com", null)));

        verifyNoInteractions(userRepository, categories, jwtService);
    }

    @Test
    @Story("Регистрация")
    @DisplayName("Пароль ровно минимальной длины и граница 72 байта допустимы")
    @Severity(SeverityLevel.CRITICAL)
    void acceptsPasswordLengthBoundaries() {
        when(userRepository.insertIfAbsent(anyString(), anyString()))
                .thenReturn(Optional.of(userId));
        when(jwtService.generateAccessToken(userId)).thenReturn("new-token");
        when(jwtService.getExpirationSeconds()).thenReturn(900L);

        for (String password : new String[]{"a".repeat(12), "a".repeat(72), "😀".repeat(18)}) {
            var response = authService.register(
                    new RegisterRequest("user@example.com", password)
            );
            assertEquals("new-token", response.accessToken());
        }

        verify(userRepository, times(3)).insertIfAbsent(
                eq("user@example.com"),
                argThat(hash -> passwordEncoder.matches("a".repeat(12), hash)
                        || passwordEncoder.matches("a".repeat(72), hash)
                        || passwordEncoder.matches("😀".repeat(18), hash))
        );
        verify(categories, times(3)).createStarterCategories(userId);
    }

    @Test
    @Story("Регистрация")
    @DisplayName("Ошибка сохранения пользователя не создаёт категории и не выдаёт токен")
    @Severity(SeverityLevel.CRITICAL)
    void propagatesUserSaveFailureWithoutStartingSession() {
        when(userRepository.insertIfAbsent(eq("user@example.com"), anyString()))
                .thenThrow(new DataAccessResourceFailureException("database down"));

        assertThrows(DataAccessResourceFailureException.class, () ->
                authService.register(new RegisterRequest("user@example.com", "valid-password")));

        verifyNoInteractions(categories, jwtService);
        verify(userRepository, never()).updateLastLoginAt(userId);
    }

    @Test
    @Story("Регистрация")
    @DisplayName("Ошибка создания стартовых категорий не выдаёт токен")
    @Severity(SeverityLevel.CRITICAL)
    void propagatesCategoryFailureWithoutStartingSession() {
        when(userRepository.insertIfAbsent(eq("user@example.com"), anyString()))
                .thenReturn(Optional.of(userId));
        org.mockito.Mockito.doThrow(new DataAccessResourceFailureException("categories failed"))
                .when(categories).createStarterCategories(userId);

        assertThrows(DataAccessResourceFailureException.class, () ->
                authService.register(new RegisterRequest("user@example.com", "valid-password")));

        verifyNoInteractions(jwtService);
        verify(userRepository, never()).updateLastLoginAt(userId);
    }

    @Test
    @Story("Успешный вход")
    @DisplayName("Активный пользователь получает JWT при верном пароле")
    @Severity(SeverityLevel.BLOCKER)
    void returnsAccessTokenForActiveUserWithCorrectPassword() {
        UserAccount account = account(
                "user@example.com",
                "correct-password",
                "ACTIVE"
        );

        when(userRepository.findByLogin("user@example.com"))
                .thenReturn(Optional.of(account));

        when(jwtService.generateAccessToken(userId))
                .thenReturn("signed.jwt.token");

        when(jwtService.getExpirationSeconds())
                .thenReturn(900L);

        var response = authService.login(new LoginRequest(
                " USER@example.com ",
                "correct-password"
        ));

        assertEquals("signed.jwt.token", response.accessToken());
        assertEquals("Bearer", response.tokenType());
        assertEquals(900L, response.expiresInSeconds());

        verify(userRepository).updateLastLoginAt(userId);
        verify(jwtService).generateAccessToken(userId);
    }

    @Test
    @Story("Отказ во входе")
    @DisplayName("Неверный пароль отклоняется без выдачи токена")
    @Severity(SeverityLevel.CRITICAL)
    void rejectsWrongPassword() {
        UserAccount account = account(
                "user@example.com",
                "correct-password",
                "ACTIVE"
        );

        when(userRepository.findByLogin("user@example.com"))
                .thenReturn(Optional.of(account));

        assertThrows(
                InvalidCredentialsException.class,
                () -> authService.login(new LoginRequest(
                        "user@example.com",
                        "wrong-password"
                ))
        );

        verify(userRepository, never()).updateLastLoginAt(userId);
        verifyNoInteractions(jwtService);
    }

    @Test
    @Story("Отказ во входе")
    @DisplayName("Заблокированная учётная запись не может войти даже с верным паролем")
    @Severity(SeverityLevel.CRITICAL)
    void rejectsBlockedAccountEvenWithCorrectPassword() {
        UserAccount account = account(
                "blocked@example.com",
                "correct-password",
                "BLOCKED"
        );

        when(userRepository.findByLogin("blocked@example.com"))
                .thenReturn(Optional.of(account));

        assertThrows(
                InvalidCredentialsException.class,
                () -> authService.login(new LoginRequest(
                        "blocked@example.com",
                        "correct-password"
                ))
        );

        verify(userRepository, never()).updateLastLoginAt(userId);
        verifyNoInteractions(jwtService);
    }

    @Test
    @Story("Отказ во входе")
    @DisplayName("Удалённая учётная запись не может войти")
    @Severity(SeverityLevel.NORMAL)
    void rejectsDeletedAccount() {
        UserAccount account = account(
                "deleted@example.com",
                "correct-password",
                "DELETED"
        );

        when(userRepository.findByLogin("deleted@example.com"))
                .thenReturn(Optional.of(account));

        assertThrows(
                InvalidCredentialsException.class,
                () -> authService.login(new LoginRequest(
                        "deleted@example.com",
                        "correct-password"
                ))
        );

        verifyNoInteractions(jwtService);
    }

    @Test
    @Story("Отказ во входе")
    @DisplayName("Неизвестный логин возвращает ошибку учётных данных")
    @Severity(SeverityLevel.NORMAL)
    void rejectsUnknownLogin() {
        when(userRepository.findByLogin("unknown@example.com"))
                .thenReturn(Optional.empty());

        assertThrows(
                InvalidCredentialsException.class,
                () -> authService.login(new LoginRequest(
                        "unknown@example.com",
                        "some-password"
                ))
        );

        verifyNoInteractions(jwtService);
    }

    @Test
    @Story("Ограничения bcrypt")
    @DisplayName("Пароль длиннее лимита bcrypt в байтах отклоняется")
    @Severity(SeverityLevel.NORMAL)
    void rejectsPasswordLongerThanBcryptLimitInBytes() {
        String password = "я".repeat(37);

        assertThrows(
                InvalidCredentialsException.class,
                () -> authService.login(new LoginRequest(
                        "user@example.com",
                        password
                ))
        );

        verifyNoInteractions(userRepository, jwtService);
    }

    @Test
    @Story("Валидация запроса")
    @DisplayName("Отсутствующий запрос, логин или пароль отклоняются")
    @Severity(SeverityLevel.NORMAL)
    void rejectsMissingCredentials() {
        assertThrows(InvalidCredentialsException.class, () -> authService.login(null));
        assertThrows(
                InvalidCredentialsException.class,
                () -> authService.login(new LoginRequest(null, "password"))
        );
        assertThrows(
                InvalidCredentialsException.class,
                () -> authService.login(new LoginRequest("user@example.com", null))
        );

        verifyNoInteractions(userRepository, jwtService);
    }

    @Test
    @Story("Валидация запроса")
    @DisplayName("Пустой логин или пароль отклоняются")
    @Severity(SeverityLevel.NORMAL)
    void rejectsBlankCredentials() {
        assertThrows(
                InvalidCredentialsException.class,
                () -> authService.login(new LoginRequest("  ", "password"))
        );
        assertThrows(
                InvalidCredentialsException.class,
                () -> authService.login(new LoginRequest("user@example.com", "  "))
        );

        verifyNoInteractions(userRepository, jwtService);
    }

    @Test
    @Story("Проверка токена доступа")
    @DisplayName("Действующий пользователь успешно аутентифицируется по токену")
    @Severity(SeverityLevel.CRITICAL)
    void authenticatesActiveAccount() {
        Actor actor = new Actor(userId);

        when(jwtService.parseAccessToken("valid-token"))
                .thenReturn(actor);

        when(userRepository.isActive(userId))
                .thenReturn(true);

        assertEquals(actor, authService.authenticate("valid-token"));
    }

    @Test
    @Story("Проверка токена доступа")
    @DisplayName("Токен перестаёт действовать после блокировки учётной записи")
    @Severity(SeverityLevel.CRITICAL)
    void rejectsTokenWhenAccountIsNoLongerActive() {
        when(jwtService.parseAccessToken("valid-token"))
                .thenReturn(new Actor(userId));

        when(userRepository.isActive(userId))
                .thenReturn(false);

        assertThrows(
                InvalidCredentialsException.class,
                () -> authService.authenticate("valid-token")
        );
    }

    @Test
    @Story("Проверка токена доступа")
    @DisplayName("Некорректная подпись токена отклоняется")
    @Severity(SeverityLevel.CRITICAL)
    void rejectsInvalidToken() {
        when(jwtService.parseAccessToken("invalid-token"))
                .thenThrow(new JwtException("Invalid token"));

        assertThrows(
                InvalidCredentialsException.class,
                () -> authService.authenticate("invalid-token")
        );

        verifyNoInteractions(userRepository);
    }

    @Test
    @Story("Проверка токена доступа")
    @DisplayName("IllegalArgumentException при разборе токена также трактуется как недействительный токен")
    @Severity(SeverityLevel.NORMAL)
    void rejectsMalformedToken() {
        when(jwtService.parseAccessToken("malformed"))
                .thenThrow(new IllegalArgumentException("malformed"));

        assertThrows(
                InvalidCredentialsException.class,
                () -> authService.authenticate("malformed")
        );

        verifyNoInteractions(userRepository);
    }

    @Test
    @Story("Ограничения bcrypt")
    @DisplayName("Вход с паролем ровно 72 байта успешен, 73 байта — отклонён")
    @Severity(SeverityLevel.CRITICAL)
    void loginEnforcesBcryptByteBoundary() {
        String maxPassword = "a".repeat(72);
        UserAccount account = account("user@example.com", maxPassword, "ACTIVE");
        when(userRepository.findByLogin("user@example.com"))
                .thenReturn(Optional.of(account));
        when(jwtService.generateAccessToken(userId)).thenReturn("token");
        when(jwtService.getExpirationSeconds()).thenReturn(900L);

        assertEquals(
                "token",
                authService.login(new LoginRequest("user@example.com", maxPassword))
                        .accessToken()
        );

        assertThrows(
                InvalidCredentialsException.class,
                () -> authService.login(new LoginRequest(
                        "user@example.com", "a".repeat(73)))
        );
    }

    private UserAccount account(
            String email,
            String password,
            String status
    ) {
        return new UserAccount(
                userId,
                email,
                passwordEncoder.encode(password),
                status
        );
    }
}
