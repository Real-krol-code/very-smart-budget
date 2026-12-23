package org.example.auth.api;

import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import io.qameta.allure.Story;
import org.example.auth.application.LoginRateLimiter;
import org.example.support.PostgresIntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;

import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Tag("integration")
@AutoConfigureMockMvc
@Epic("Аутентификация")
@Feature("Ограничение частоты запросов входа")
class AuthRateLimitIntegrationTest extends PostgresIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private LoginRateLimiter rateLimiter;

    @BeforeEach
    void resetLimiter() {
        rateLimiter.reset();
    }

    @Test
    @Story("Rate limiting")
    @DisplayName("Шестой запрос входа за минуту возвращает 429 с Retry-After")
    @Severity(SeverityLevel.CRITICAL)
    void sixthLoginWithinWindowReturns429WithRetryAfter() throws Exception {
        String body = """
                {"login":"nobody-%s","password":"wrong-password"}
                """.formatted(UUID.randomUUID());

        for (int i = 0; i < 5; i++) {
            mockMvc.perform(post("/v1/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isUnauthorized());
        }

        mockMvc.perform(post("/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string("Retry-After", matchesPattern("\\d+")))
                .andExpect(jsonPath("$.code").value("RATE_LIMITED"));
    }

    @Test
    @Story("Rate limiting")
    @DisplayName("В пределах лимита все отказы — 401, а не 429")
    @Severity(SeverityLevel.NORMAL)
    void withinLimitOnlyUnauthorized() throws Exception {
        String body = """
                {"login":"nobody-%s","password":"wrong-password"}
                """.formatted(UUID.randomUUID());

        for (int i = 0; i < 5; i++) {
            mockMvc.perform(post("/v1/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isUnauthorized());
        }
    }

    @Test
    @Story("Rate limiting")
    @DisplayName("Шестая регистрация за минуту возвращает 429 с Retry-After")
    @Severity(SeverityLevel.CRITICAL)
    void sixthRegistrationWithinWindowReturns429WithRetryAfter() throws Exception {
        for (int i = 0; i < 5; i++) {
            mockMvc.perform(post("/v1/auth/register")
                            .with(request -> {
                                request.setRemoteAddr("198.51.100.70");
                                return request;
                            })
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"email":"rl-%s@example.com","password":"short"}
                                    """.formatted(UUID.randomUUID())))
                    .andExpect(status().isBadRequest());
        }

        mockMvc.perform(post("/v1/auth/register")
                        .with(request -> {
                            request.setRemoteAddr("198.51.100.70");
                            return request;
                        })
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"rl-%s@example.com","password":"short"}
                                """.formatted(UUID.randomUUID())))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string("Retry-After", matchesPattern("\\d+")))
                .andExpect(jsonPath("$.code").value("RATE_LIMITED"));
    }

    @Test
    @Story("Rate limiting")
    @DisplayName("Подмена X-Forwarded-For не обходит лимит входа")
    @Severity(SeverityLevel.CRITICAL)
    void spoofedForwardedForDoesNotBypassLoginLimit() throws Exception {
        String body = """
                {"login":"spoof-%s@example.com","password":"wrong-password"}
                """.formatted(UUID.randomUUID());

        for (int i = 0; i < 5; i++) {
            mockMvc.perform(post("/v1/auth/login")
                            .header("X-Forwarded-For", "203.0.113." + (i + 1))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isUnauthorized());
        }

        mockMvc.perform(post("/v1/auth/login")
                        .header("X-Forwarded-For", "203.0.113.250")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string("Retry-After", matchesPattern("\\d+")))
                .andExpect(jsonPath("$.code").value("RATE_LIMITED"));
    }

    @Test
    @Story("Rate limiting")
    @DisplayName("Подмена X-Forwarded-For не обходит лимит регистрации")
    @Severity(SeverityLevel.CRITICAL)
    void spoofedForwardedForDoesNotBypassRegistrationLimit() throws Exception {
        for (int i = 0; i < 5; i++) {
            mockMvc.perform(post("/v1/auth/register")
                            .header("X-Forwarded-For", "203.0.113." + (i + 1))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"email":"spoof-reg-%s@example.com","password":"short"}
                                    """.formatted(UUID.randomUUID())))
                    .andExpect(status().isBadRequest());
        }

        mockMvc.perform(post("/v1/auth/register")
                        .header("X-Forwarded-For", "203.0.113.250")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"spoof-reg-%s@example.com","password":"short"}
                                """.formatted(UUID.randomUUID())))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string("Retry-After", matchesPattern("\\d+")))
                .andExpect(jsonPath("$.code").value("RATE_LIMITED"));
    }
}
