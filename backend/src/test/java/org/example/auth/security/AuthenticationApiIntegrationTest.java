package org.example.auth.security;

import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import io.qameta.allure.Story;
import org.example.support.PostgresIntegrationTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.test.support.ForbiddenTestController;
import tools.jackson.databind.json.JsonMapper;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Tag("integration")
@AutoConfigureMockMvc
@Import(ForbiddenTestController.class)
@Epic("Аутентификация")
@Feature("HTTP API аутентификации")
class AuthenticationApiIntegrationTest extends PostgresIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtService jwtService;

    private final JsonMapper json = JsonMapper.builder().build();

    @Test
    @Story("Регистрация")
    @DisplayName("Новый пользователь получает JWT и может войти повторно")
    void registersAndLogsIn() throws Exception {
        String email = uniqueEmail();
        var result = mockMvc.perform(post("/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":" %s ","password":"valid-pass12"}
                                """.formatted(email.toUpperCase(java.util.Locale.ROOT))))
                .andExpect(status().isCreated())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.expiresInSeconds").value(900))
                .andExpect(jsonPath("$.password").doesNotExist())
                .andReturn();
        var token = json.readTree(result.getResponse().getContentAsString()).get("accessToken").asString();
        var id = jdbc.queryForObject("SELECT id FROM users WHERE email = ?", UUID.class, email);
        var hash = jdbc.queryForObject("SELECT password_hash FROM users WHERE email = ?", String.class, email);
        assertTrue(passwordEncoder.matches("valid-pass12", hash));
        mockMvc.perform(get("/v1/auth/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value(id.toString()));
        mockMvc.perform(get("/v1/categories").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").isNotEmpty());
        mockMvc.perform(post("/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"%s","password":"another-password"}
                                """.formatted(email)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EMAIL_ALREADY_EXISTS"));
        assertEquals(hash, jdbc.queryForObject("SELECT password_hash FROM users WHERE id = ?", String.class, id));
        mockMvc.perform(post("/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"login":"%s","password":"valid-pass12"}
                                """.formatted(email)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty());
    }

    @Test
    @Story("Регистрация")
    @DisplayName("Некорректные данные и лишние поля отклоняются")
    void rejectsInvalidRegistration() throws Exception {
        for (String body : new String[]{
                "{}",
                "{\"email\":\"invalid\",\"password\":\"valid-password\"}",
                "{\"email\":\"a@example.org\",\"password\":\"short\"}",
                "{\"email\":\"a@example.org\",\"password\":\"            \"}",
                "{\"email\":\"a@example.org\",\"password\":\"valid-password\",\"role\":\"ADMIN\"}"
        }) {
            mockMvc.perform(post("/v1/auth/register").contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        }
        mockMvc.perform(get("/v1/auth/register")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/v1/auth/me")).andExpect(status().isUnauthorized());
    }

    @Test
    @Story("Вход и текущий пользователь")
    @DisplayName("Логин возвращает JWT, а /me читает его и не кешируется")
    @Severity(SeverityLevel.BLOCKER)
    void logsInAndReadsCurrentUser() throws Exception {
        String email = uniqueEmail();
        UUID userId = insertUser(email);
        jdbc.update(
                "UPDATE users SET password_hash = ? WHERE id = ?",
                passwordEncoder.encode("correct-password"),
                userId
        );

        MvcResult login = mockMvc.perform(post("/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"login":"%s","password":"correct-password"}
                                """.formatted(email)))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.expiresInSeconds").value(900))
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andReturn();
        String token = json.readTree(login.getResponse().getContentAsString())
                .get("accessToken")
                .asString();

        mockMvc.perform(get("/v1/auth/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(jsonPath("$.userId").value(userId.toString()));
    }

    @Test
    @Story("Отказ во входе")
    @DisplayName("Неверные учётные данные возвращают 401 с WWW-Authenticate")
    @Severity(SeverityLevel.CRITICAL)
    void rejectsInvalidCredentialsOverHttp() throws Exception {
        mockMvc.perform(post("/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"login":"missing@example.com","password":"wrong-password"}
                                """))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    @Story("Защита API")
    @DisplayName("Отсутствующий, некорректный и невалидный JWT возвращают 401")
    @Severity(SeverityLevel.CRITICAL)
    void rejectsUnauthenticatedRequests() throws Exception {
        mockMvc.perform(get("/v1/goals"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));

        mockMvc.perform(get("/v1/goals")
                        .header(HttpHeaders.AUTHORIZATION, "Token not-bearer"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/v1/goals")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer not-a-jwt"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @Story("Защита API")
    @DisplayName("AccessDeniedException от контроллера преобразуется в 403")
    @Severity(SeverityLevel.CRITICAL)
    void returnsForbiddenFromAccessDeniedHandler() throws Exception {
        UUID userId = insertUser(uniqueEmail());
        String token = jwtService.generateAccessToken(userId);

        mockMvc.perform(get("/v1/test/forbidden")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.code").value("FORBIDDEN"))
                .andExpect(jsonPath("$.message")
                        .value("Недостаточно прав для выполнения операции"));
    }

    private static String uniqueEmail() {
        return "auth-api-" + UUID.randomUUID() + "@example.com";
    }
}
