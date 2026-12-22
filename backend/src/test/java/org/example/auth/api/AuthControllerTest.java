package org.example.auth.api;

import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import io.qameta.allure.Story;
import jakarta.servlet.http.HttpServletRequest;
import org.example.auth.application.AuthModule;
import org.example.auth.application.LoginRateLimiter;
import org.example.auth.application.RateLimitExceededException;
import org.example.auth.domain.Actor;
import org.example.auth.security.ClientIpResolver;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Epic("Аутентификация")
@Feature("HTTP API аутентификации")
class AuthControllerTest {

    private AuthModule authModule;
    private LoginRateLimiter rateLimiter;
    private AuthController controller;

    @BeforeEach
    void setUp() {
        authModule = mock(AuthModule.class);
        rateLimiter = mock(LoginRateLimiter.class);
        controller = new AuthController(
                authModule,
                rateLimiter,
                new ClientIpResolver("")
        );
    }

    private static HttpServletRequest mockRequest(String ip) {
        HttpServletRequest req = mock(HttpServletRequest.class);
        when(req.getRemoteAddr()).thenReturn(ip);
        when(req.getHeader("X-Forwarded-For")).thenReturn(null);
        return req;
    }

    @Test
    @Story("Регистрация")
    @DisplayName("Строковое представление запросов и ответа скрывает секреты")
    @Severity(SeverityLevel.NORMAL)
    void credentialsAreRedactedFromToString() {
        var register = new RegisterRequest("user@example.com", "test-password");
        var login = new LoginRequest("user@example.com", "test-password");
        var response = new LoginResponse("secret.jwt.token", "Bearer", 900);

        assertEquals("RegisterRequest[redacted]", register.toString());
        assertEquals("LoginRequest[redacted]", login.toString());
        assertEquals("LoginResponse[redacted]", response.toString());
    }

    @Test
    @Story("Регистрация")
    @DisplayName("Успешная регистрация возвращает 201, no-store и проверяет лимит")
    @Severity(SeverityLevel.CRITICAL)
    void registerReturnsCreatedNoStoreResponse() {
        RegisterRequest request = new RegisterRequest("user@example.com", "valid-password");
        LoginResponse loginResponse = new LoginResponse("new-token", "Bearer", 900);
        when(rateLimiter.tryAcquireRegistration("127.0.0.1")).thenReturn(true);
        when(authModule.register(request)).thenReturn(loginResponse);

        ResponseEntity<LoginResponse> response =
                controller.register(request, mockRequest("127.0.0.1"));

        assertEquals(HttpStatus.CREATED, response.getStatusCode());
        assertEquals("no-store", response.getHeaders().getFirst(HttpHeaders.CACHE_CONTROL));
        assertEquals(loginResponse, response.getBody());
        verify(rateLimiter).tryAcquireRegistration("127.0.0.1");
        verify(authModule).register(request);
    }

    @Test
    @Story("Регистрация")
    @DisplayName("Превышение лимита регистрации не создаёт пользователя")
    @Severity(SeverityLevel.CRITICAL)
    void registerRejectsWhenRateLimitExceeded() {
        RegisterRequest request = new RegisterRequest("user@example.com", "valid-password");
        when(rateLimiter.tryAcquireRegistration("10.0.0.1")).thenReturn(false);
        when(rateLimiter.retryAfterSecondsForRegistration("10.0.0.1")).thenReturn(30L);

        RateLimitExceededException exception = assertThrows(
                RateLimitExceededException.class,
                () -> controller.register(request, mockRequest("10.0.0.1"))
        );

        assertEquals(30L, exception.retryAfterSeconds());
        assertEquals(429, exception.status().value());
        verify(authModule, never()).register(any());
    }

    @Test
    @Story("HTTP API аутентификации")
    @DisplayName("Успешный логин возвращает токен с запретом кеширования и проверяет лимит")
    @Severity(SeverityLevel.CRITICAL)
    void loginReturnsNoStoreResponse() {
        LoginRequest request = new LoginRequest("user@example.com", "password");
        LoginResponse loginResponse = new LoginResponse("token", "Bearer", 900);
        when(authModule.login(request)).thenReturn(loginResponse);
        when(rateLimiter.tryAcquireLogin("127.0.0.1", "user@example.com")).thenReturn(true);

        ResponseEntity<LoginResponse> response =
                controller.login(request, mockRequest("127.0.0.1"));

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals("no-store", response.getHeaders().getFirst(HttpHeaders.CACHE_CONTROL));
        assertEquals(loginResponse, response.getBody());
        verify(rateLimiter).tryAcquireLogin("127.0.0.1", "user@example.com");
        verify(authModule).login(request);
    }

    @Test
    @Story("HTTP API аутентификации")
    @DisplayName("При превышении лимита логина выбрасывается RateLimitExceededException")
    @Severity(SeverityLevel.CRITICAL)
    void loginRejectsWhenRateLimitExceeded() {
        LoginRequest request = new LoginRequest("user@example.com", "password");
        when(rateLimiter.tryAcquireLogin("10.0.0.1", "user@example.com")).thenReturn(false);
        when(rateLimiter.retryAfterSecondsForLogin("10.0.0.1", "user@example.com"))
                .thenReturn(30L);

        RateLimitExceededException exception = assertThrows(
                RateLimitExceededException.class,
                () -> controller.login(request, mockRequest("10.0.0.1"))
        );

        assertEquals(30L, exception.retryAfterSeconds());
        verify(authModule, never()).login(any());
    }

    @Test
    @Story("HTTP API аутентификации")
    @DisplayName("X-Forwarded-For не подменяет адрес без настроенных доверенных proxy")
    @Severity(SeverityLevel.CRITICAL)
    void loginIgnoresForwardedAddressFromUntrustedPeer() {
        LoginRequest request = new LoginRequest("user@example.com", "password");
        LoginResponse response = new LoginResponse("token", "Bearer", 900);
        when(authModule.login(request)).thenReturn(response);
        when(rateLimiter.tryAcquireLogin("192.0.2.5", "user@example.com")).thenReturn(true);

        HttpServletRequest forwarded = mock(HttpServletRequest.class);
        when(forwarded.getRemoteAddr()).thenReturn("192.0.2.5");
        when(forwarded.getHeader("X-Forwarded-For"))
                .thenReturn("203.0.113.7, 10.0.0.1");

        controller.login(request, forwarded);

        verify(rateLimiter).tryAcquireLogin("192.0.2.5", "user@example.com");
        verify(rateLimiter, never()).tryAcquireLogin("203.0.113.7", "user@example.com");
        verify(rateLimiter, never()).tryAcquireLogin("10.0.0.1", "user@example.com");
    }

    @Test
    @Story("HTTP API аутентификации")
    @DisplayName("GET /v1/auth/me возвращает идентификатор текущего пользователя без кеширования")
    @Severity(SeverityLevel.CRITICAL)
    void currentUserReturnsActorId() {
        UUID userId = UUID.randomUUID();

        ResponseEntity<CurrentUserResponse> response =
                controller.currentUser(new Actor(userId));

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals("no-store", response.getHeaders().getFirst(HttpHeaders.CACHE_CONTROL));
        assertEquals(userId, response.getBody().userId());
    }
}
