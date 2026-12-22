package org.example.auth.security;

import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import io.qameta.allure.Story;
import org.example.auth.application.LoginRateLimiter;
import org.example.budget.CategoryRepository;
import org.example.support.PostgresIntegrationTest;
import org.junit.jupiter.api.BeforeEach;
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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.test.support.ForbiddenTestController;
import tools.jackson.databind.json.JsonMapper;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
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

    @Autowired
    private LoginRateLimiter rateLimiter;

    @Autowired
    private CategoryRepository categoryRepository;

    private final JsonMapper json = JsonMapper.builder().build();

    @BeforeEach
    void resetRateLimits() {
        rateLimiter.reset();
    }

    @Test
    @Story("Регистрация")
    @DisplayName("Новый пользователь получает JWT и может войти повторно")
    @Severity(SeverityLevel.BLOCKER)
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
        assertFalse(hash.contains("valid-pass12"));
        assertTrue(hash.startsWith("$2a$") || hash.startsWith("$2b$"));
        assertEquals("12", hash.split("\\$")[2]);
        assertNotNull(jdbc.queryForObject(
                "SELECT last_login_at FROM users WHERE id = ?", java.sql.Timestamp.class, id));
        String responseBody = result.getResponse().getContentAsString();
        assertFalse(responseBody.contains("valid-pass12"));
        assertFalse(responseBody.toLowerCase(java.util.Locale.ROOT).contains("password"));

        assertEquals(6, countCategories(id));
        assertEquals(6, jdbc.queryForObject(
                "SELECT COUNT(DISTINCT LOWER(name)) FROM categories WHERE user_id = ?",
                Integer.class, id));
        assertEquals(0, jdbc.queryForObject("""
                        SELECT COUNT(*) FROM categories
                        WHERE user_id = ? AND (NOT is_active OR category_type <> 'EXPENSE')
                        """, Integer.class, id));
        assertEquals("ACTIVE", jdbc.queryForObject(
                "SELECT account_status FROM users WHERE id = ?", String.class, id));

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
        assertEquals(6, countCategories(id));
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
    @Severity(SeverityLevel.CRITICAL)
    void rejectsInvalidRegistration() throws Exception {
        for (String body : new String[]{
                "{}",
                "{\"email\":\"invalid\",\"password\":\"valid-password\"}",
                "{\"email\":\"a@example.org\",\"password\":\"short\"}",
                "{\"email\":\"a@example.org\",\"password\":\"            \"}",
                "{\"email\":\"a@example.org\",\"password\":\"" + "a".repeat(73) + "\"}",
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
    @Story("Регистрация")
    @DisplayName("Некорректные email отклоняются, а граничные пароли принимаются")
    @Severity(SeverityLevel.CRITICAL)
    void validatesEmailAndPasswordBoundariesOverHttp() throws Exception {
        for (String email : new String[]{
                "invalid",
                "user@",
                "@example.com",
                "user@@example.com",
                "user name@example.com"
        }) {
            mockMvc.perform(registerRequest(
                            "{\"email\":\"%s\",\"password\":\"valid-pass12\"}".formatted(email),
                            "198.51.100.30"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        }

        String minPassword = "a".repeat(12);
        String minEmail = uniqueEmail();
        mockMvc.perform(registerRequest(
                        "{\"email\":\"%s\",\"password\":\"%s\"}".formatted(minEmail, minPassword),
                        "198.51.100.31"))
                .andExpect(status().isCreated());
        assertEquals(12, minPassword.length());
        var minHash = jdbc.queryForObject(
                "SELECT password_hash FROM users WHERE email = ?", String.class, minEmail);
        assertTrue(passwordEncoder.matches(minPassword, minHash));

        String maxPassword = "b".repeat(72);
        String maxEmail = uniqueEmail();
        mockMvc.perform(registerRequest(
                        "{\"email\":\"%s\",\"password\":\"%s\"}".formatted(maxEmail, maxPassword),
                        "198.51.100.32"))
                .andExpect(status().isCreated());
        var maxHash = jdbc.queryForObject(
                "SELECT password_hash FROM users WHERE email = ?", String.class, maxEmail);
        assertTrue(passwordEncoder.matches(maxPassword, maxHash));
    }

    @Test
    @Story("Регистрация")
    @DisplayName("Параллельные регистрации с одинаковым email создают одного пользователя и одни категории")
    @Severity(SeverityLevel.CRITICAL)
    void concurrentRegistrationCreatesSingleUser() throws Exception {
        String email = uniqueEmail();
        String body = """
                {"email":"%s","password":"valid-pass12"}
                """.formatted(email);
        int attempts = 4;
        ExecutorService executor = Executors.newFixedThreadPool(attempts);
        CountDownLatch ready = new CountDownLatch(attempts);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Integer>> futures = new ArrayList<>();
        try {
            for (int index = 0; index < attempts; index++) {
                String clientIp = "203.0.113." + (index + 10);
                futures.add(executor.submit(() -> {
                    ready.countDown();
                    start.await(10, TimeUnit.SECONDS);
                    return mockMvc.perform(registerRequest(body, clientIp))
                            .andReturn()
                            .getResponse()
                            .getStatus();
                }));
            }
            assertTrue(ready.await(10, TimeUnit.SECONDS));
            start.countDown();
            List<Integer> statuses = new ArrayList<>();
            for (Future<Integer> future : futures) {
                statuses.add(future.get(30, TimeUnit.SECONDS));
            }

            assertEquals(1, statuses.stream().filter(status -> status == 201).count());
            assertEquals(
                    attempts - 1,
                    statuses.stream().filter(status -> status == 409).count()
            );
        } finally {
            executor.shutdownNow();
        }

        UUID userId = jdbc.queryForObject(
                "SELECT id FROM users WHERE lower(email) = lower(?)", UUID.class, email);
        assertEquals(1, jdbc.queryForObject(
                "SELECT COUNT(*) FROM users WHERE lower(email) = lower(?)",
                Integer.class, email));
        assertEquals(6, countCategories(userId));
        assertEquals(6, jdbc.queryForObject(
                "SELECT COUNT(DISTINCT LOWER(name)) FROM categories WHERE user_id = ?",
                Integer.class, userId));
    }

    @Test
    @Story("Регистрация")
    @DisplayName("Ошибка создания стартовых категорий откатывает пользователя и допускает повтор")
    @Severity(SeverityLevel.CRITICAL)
    void rollsBackUserWhenStarterCategoryCreationFails() throws Exception {
        String email = uniqueEmail();
        String body = """
                {"email":"%s","password":"valid-pass12"}
                """.formatted(email);
        String suffix = UUID.randomUUID().toString().replace("-", "");
        String function = "fail_starter_categories_" + suffix;
        String trigger = "fail_starter_categories_trigger_" + suffix;

        try {
            jdbc.execute("""
                    CREATE FUNCTION %s() RETURNS trigger LANGUAGE plpgsql AS $$
                    BEGIN
                        IF NEW.user_id = (
                            SELECT id FROM users WHERE lower(email) = lower('%s')
                        ) THEN
                            RAISE EXCEPTION 'forced_starter_category_failure';
                        END IF;
                        RETURN NEW;
                    END;
                    $$;
                    """.formatted(function, email));
            jdbc.execute("""
                    CREATE TRIGGER %s
                    BEFORE INSERT ON categories
                    FOR EACH ROW EXECUTE FUNCTION %s();
                    """.formatted(trigger, function));

            mockMvc.perform(registerRequest(body, "198.51.100.40"))
                    .andExpect(status().isInternalServerError())
                    .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"));

            assertEquals(0, jdbc.queryForObject(
                    "SELECT COUNT(*) FROM users WHERE lower(email) = lower(?)",
                    Integer.class, email));
        } finally {
            jdbc.execute("DROP TRIGGER IF EXISTS " + trigger + " ON categories");
            jdbc.execute("DROP FUNCTION IF EXISTS " + function + "()");
        }

        mockMvc.perform(registerRequest(body, "198.51.100.41"))
                .andExpect(status().isCreated());
        UUID userId = jdbc.queryForObject(
                "SELECT id FROM users WHERE lower(email) = lower(?)", UUID.class, email);
        assertEquals(1, jdbc.queryForObject(
                "SELECT COUNT(*) FROM users WHERE lower(email) = lower(?)",
                Integer.class, email));
        assertEquals(6, countCategories(userId));
    }

    @Test
    @Story("Регистрация")
    @DisplayName("Стартовые категории создаются один раз даже при повторе и при наличии своей категории")
    @Severity(SeverityLevel.CRITICAL)
    void starterCategoriesAreIdempotent() {
        String email = uniqueEmail();
        UUID userId = insertUser(email);
        jdbc.update("""
                INSERT INTO categories (user_id, name, category_type, is_active)
                VALUES (?, 'Моя категория', 'EXPENSE', TRUE)
                """, userId);

        categoryRepository.createStarterCategories(userId);
        categoryRepository.createStarterCategories(userId);

        assertEquals(7, countCategories(userId));
        assertEquals(6, jdbc.queryForObject("""
                SELECT COUNT(*) FROM categories
                WHERE user_id = ? AND name IN (
                    'Продукты', 'Покупки', 'Кафе и рестораны',
                    'Транспорт', 'Развлечения', 'Здоровье'
                )
                """, Integer.class, userId));
    }

    @Test
    @Story("Регистрация")
    @DisplayName("Заблокированный и удалённый пользователь не может войти или использовать прежний JWT")
    @Severity(SeverityLevel.CRITICAL)
    void blockedAndDeletedUsersAreRejected() throws Exception {
        String email = uniqueEmail();
        UUID userId = insertUser(email);
        jdbc.update("UPDATE users SET password_hash = ? WHERE id = ?",
                passwordEncoder.encode("BlockedPass123!"), userId);
        String loginBody = """
                {"login":"%s","password":"BlockedPass123!"}
                """.formatted(email);
        String token = jwtService.generateAccessToken(userId);

        jdbc.update("UPDATE users SET account_status = 'BLOCKED' WHERE id = ?", userId);
        mockMvc.perform(post("/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginBody))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
        mockMvc.perform(get("/v1/auth/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(registerRequest("""
                        {"email":"%s","password":"AnotherPass123!"}
                        """.formatted(email), "198.51.100.50"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EMAIL_ALREADY_EXISTS"));

        jdbc.update("UPDATE users SET account_status = 'DELETED' WHERE id = ?", userId);
        mockMvc.perform(post("/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginBody))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/v1/auth/me")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isUnauthorized());
        assertEquals("DELETED", jdbc.queryForObject(
                "SELECT account_status FROM users WHERE id = ?", String.class, userId));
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

    private static MockHttpServletRequestBuilder registerRequest(String body, String clientIp) {
        return post("/v1/auth/register")
                .with(request -> {
                    request.setRemoteAddr(clientIp);
                    return request;
                })
                .contentType(MediaType.APPLICATION_JSON)
                .content(body);
    }

    private int countCategories(UUID userId) {
        return jdbc.queryForObject(
                "SELECT COUNT(*) FROM categories WHERE user_id = ?",
                Integer.class,
                userId
        );
    }
}
