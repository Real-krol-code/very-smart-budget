package org.example.auth.api;

import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import io.qameta.allure.Story;
import org.example.auth.application.AuthModule;
import org.example.auth.domain.Actor;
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

@Epic("Аутентификация")
@Feature("HTTP API аутентификации")
class AuthControllerTest {

    @Test
    @Story("HTTP API аутентификации")
    @DisplayName("Успешный логин возвращает токен с запретом кеширования")
    @Severity(SeverityLevel.CRITICAL)
    void loginReturnsNoStoreResponse() {
        AuthModule authModule = mock(AuthModule.class);
        AuthController controller = new AuthController(authModule);
        LoginRequest request = new LoginRequest("user@example.com", "password");
        LoginResponse loginResponse = new LoginResponse("token", "Bearer", 900);
        when(authModule.login(request)).thenReturn(loginResponse);

        ResponseEntity<LoginResponse> response = controller.login(request);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals("no-store", response.getHeaders().getFirst(HttpHeaders.CACHE_CONTROL));
        assertEquals(loginResponse, response.getBody());
        verify(authModule).login(request);
    }

    @Test
    @Story("HTTP API аутентификации")
    @DisplayName("GET /v1/auth/me возвращает идентификатор текущего пользователя без кеширования")
    @Severity(SeverityLevel.CRITICAL)
    void currentUserReturnsActorId() {
        AuthModule authModule = mock(AuthModule.class);
        AuthController controller = new AuthController(authModule);
        UUID userId = UUID.randomUUID();

        ResponseEntity<CurrentUserResponse> response =
                controller.currentUser(new Actor(userId));

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertEquals("no-store", response.getHeaders().getFirst(HttpHeaders.CACHE_CONTROL));
        assertEquals(userId, response.getBody().userId());
    }
}
