package org.example.auth.api;

import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import io.qameta.allure.Story;
import org.example.auth.application.AuthModule;
import org.example.auth.application.LoginRateLimiter;
import org.example.auth.domain.Actor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.any;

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
        controller = new AuthController(authModule, rateLimiter);
    }

    private static jakarta.servlet.http.HttpServletRequest mockRequest(String ip) {
        jakarta.servlet.http.HttpServletRequest req = mock(jakarta.servlet.http.HttpServletRequest.class);
        when(req.getRemoteAddr()).thenReturn(ip);
        when(req.getHeader("X-Forwarded-For")).thenReturn(null);
        return req;
    }

    @Test
    @Story("Регистрация")
    @DisplayName("Строковое представление запроса регистрации скрывает почту и пароль")
    void registrationRequestHidesCredentials() {
        var request = new RegisterRequest("user@example.com", "test-password");

        assertEquals("RegisterRequest[redacted]", request.toString());
    }

    @Test
    @Story("HTTP API аутентификации")
    @DisplayName("Успешный логин возвращает токен с запретом кеширования и проверяет лимит")
    @Severity(SeverityLevel.CRITICAL)
    void loginReturnsNoStoreResponse() {
        LoginRequest request = new LoginRequest("user@example.com", "password");
        LoginResponse loginResponse = new LoginResponse("token", "Bearer", 900);
        when(authModule.login(request)).thenReturn(loginResponse);
        when(rateLimiter.tryAcquire(any())).thenReturn(true);

        ResponseEntity<LoginResponse> response =
                controller.login(request, mockRequest("127.0.0.1"));

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals("no-store", response.getHeaders().getFirst(HttpHeaders.CACHE_CONTROL));
        assertEquals(loginResponse, response.getBody());
        verify(rateLimiter).tryAcquire("127.0.0.1");
        verify(authModule).login(request);
    }

    @Test
    @Story("HTTP API аутентификации")
    @DisplayName("При превышении лимита выбрасывается RateLimitExceededException")
    @Severity(SeverityLevel.CRITICAL)
    void loginRejectsWhenRateLimitExceeded() {
        LoginRequest request = new LoginRequest("user@example.com", "password");
        when(rateLimiter.tryAcquire(any())).thenReturn(false);
        when(rateLimiter.retryAfterSeconds(any())).thenReturn(30L);

        org.example.auth.application.RateLimitExceededException exception =
                org.junit.jupiter.api.Assertions.assertThrows(
                        org.example.auth.application.RateLimitExceededException.class,
                        () -> controller.login(request, mockRequest("10.0.0.1"))
                );

        assertEquals(30L, exception.retryAfterSeconds());
    }

    @Test
    @Story("HTTP API аутентификации")
    @DisplayName("Лимит использует первый X-Forwarded-For, а пустой заголовок игнорирует")
    @Severity(SeverityLevel.NORMAL)
    void loginUsesForwardedAddressAndIgnoresBlankHeader() {
        LoginRequest request = new LoginRequest("user@example.com", "password");
        LoginResponse response = new LoginResponse("token", "Bearer", 900);
        when(authModule.login(request)).thenReturn(response);
        when(rateLimiter.tryAcquire(any())).thenReturn(true);

        jakarta.servlet.http.HttpServletRequest forwarded =
                mock(jakarta.servlet.http.HttpServletRequest.class);
        when(forwarded.getHeader("X-Forwarded-For")).thenReturn(" 203.0.113.7, 10.0.0.1 ");
        controller.login(request, forwarded);

        jakarta.servlet.http.HttpServletRequest blank =
                mock(jakarta.servlet.http.HttpServletRequest.class);
        when(blank.getHeader("X-Forwarded-For")).thenReturn("   ");
        when(blank.getRemoteAddr()).thenReturn("192.0.2.5");
        controller.login(request, blank);

        verify(rateLimiter).tryAcquire("203.0.113.7");
        verify(rateLimiter).tryAcquire("192.0.2.5");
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
