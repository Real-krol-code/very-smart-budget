package org.example.finance;

import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import io.qameta.allure.Story;
import org.example.auth.security.JwtService;
import org.example.support.PostgresIntegrationTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.json.JsonMapper;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@Tag("integration")
@AutoConfigureMockMvc
@Epic("Финансовые цели")
@Feature("HTTP API целей")
class GoalApiIntegrationTest extends PostgresIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    private final JsonMapper json = JsonMapper.builder().build();

    private static LocalDate future() { return LocalDate.now(ZoneOffset.UTC).plusMonths(6); }
    private static String key() { return "key-" + UUID.randomUUID(); }

    @Test
    @Story("Создание, чтение и список целей")
    @DisplayName("Цель создаётся, читается по id и попадает в список-массив")
    @Severity(SeverityLevel.BLOCKER)
    void createsListsAndReadsGoal() throws Exception {
        UUID userId = insertUser(uniqueEmail());
        String token = token(userId);

        MvcResult created = mockMvc.perform(post("/v1/goals")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .header("Idempotency-Key", key())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Отпуск","targetMinor":100000,"deadline":"%s"}
                                """.formatted(future())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Отпуск"))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.targetMinor").value(100000))
                .andReturn();
        String goalId = json.readTree(created.getResponse().getContentAsString()).get("id").asString();

        mockMvc.perform(get("/v1/goals")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(goalId));

        mockMvc.perform(get("/v1/goals/" + goalId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(goalId))
                .andExpect(jsonPath("$.targetMinor").value(100000));
    }

    @Test
    @Story("Валидация запросов")
    @DisplayName("Схема -> 400 INVALID_REQUEST, дедлайн в прошлом -> 422 DEADLINE_IN_PAST")
    @Severity(SeverityLevel.CRITICAL)
    void validatesCreateRequest() throws Exception {
        UUID userId = insertUser(uniqueEmail());
        String token = token(userId);

        mockMvc.perform(post("/v1/goals")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .header("Idempotency-Key", key())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":" ","targetMinor":1000,"deadline":"%s"}
                                """.formatted(future())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"))
                .andExpect(jsonPath("$.details[0].field").isNotEmpty());

        mockMvc.perform(post("/v1/goals")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .header("Idempotency-Key", key())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Цель","targetMinor":1000,"deadline":"%s"}
                                """.formatted(LocalDate.now(ZoneOffset.UTC).minusDays(1))))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.details[0].reason").value("DEADLINE_IN_PAST"));
    }

    @Test
    @Story("Пополнение цели")
    @DisplayName("Пополнение идемпотентно; иное тело 409, пустой ключ 400, чужая цель 404")
    @Severity(SeverityLevel.BLOCKER)
    void contributesIdempotentlyAndHandlesConflicts() throws Exception {
        UUID userId = insertUser(uniqueEmail());
        String token = token(userId);
        String goalId = createGoal(token);
        String k = key();
        String body = """
                {"amountMinor":10000}
                """;

        mockMvc.perform(post("/v1/goals/" + goalId + "/contributions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .header("Idempotency-Key", k)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.amountMinor").value(10000))
                .andExpect(jsonPath("$.goal.savedMinor").value(10000));

        mockMvc.perform(post("/v1/goals/" + goalId + "/contributions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .header("Idempotency-Key", k)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.goal.savedMinor").value(10000));

        mockMvc.perform(post("/v1/goals/" + goalId + "/contributions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .header("Idempotency-Key", k)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"amountMinor":20000}
                                """))
                .andExpect(status().isConflict());

        mockMvc.perform(post("/v1/goals/" + goalId + "/contributions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .header("Idempotency-Key", " ")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"amountMinor":1}
                                """))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/v1/goals/" + UUID.randomUUID() + "/contributions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .header("Idempotency-Key", key())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"amountMinor":1}
                                """))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/v1/goals/" + UUID.randomUUID())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isNotFound());
    }

    private String createGoal(String token) throws Exception {
        MvcResult result = mockMvc.perform(post("/v1/goals")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .header("Idempotency-Key", key())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Цель","targetMinor":100000,"deadline":"%s"}
                                """.formatted(future())))
                .andExpect(status().isCreated())
                .andReturn();
        return json.readTree(result.getResponse().getContentAsString()).get("id").asString();
    }

    private String token(UUID userId) { return jwtService.generateAccessToken(userId); }

    private static String uniqueEmail() { return "goal-api-" + UUID.randomUUID() + "@example.com"; }
}