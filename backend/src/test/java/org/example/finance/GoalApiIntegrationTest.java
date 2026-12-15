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

    @Test
    @Story("Создание, чтение и список целей")
    @DisplayName("Цель создаётся, читается по id и попадает в список с фильтром статуса")
    @Severity(SeverityLevel.BLOCKER)
    void createsListsAndReadsGoal() throws Exception {
        UUID userId = insertUser(uniqueEmail());
        String token = token(userId);

        MvcResult created = mockMvc.perform(post("/v1/goals")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Отпуск","description":"Поездка",
                                 "targetAmount":1000.00,"currency":"RUB",
                                 "targetDate":"%s"}
                                """.formatted(LocalDate.now(ZoneOffset.UTC).plusMonths(6))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Отпуск"))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andReturn();
        String goalId = json.readTree(created.getResponse().getContentAsString())
                .get("id")
                .asString();

        mockMvc.perform(get("/v1/goals")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .param("status", "ACTIVE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].id").value(goalId));

        mockMvc.perform(get("/v1/goals/" + goalId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(goalId))
                .andExpect(jsonPath("$.targetAmount").value(1000.00));
    }

    @Test
    @Story("Валидация запросов")
    @DisplayName("Некорректная цель и недопустимый лимит возвращают 400")
    @Severity(SeverityLevel.CRITICAL)
    void validatesCreateRequestAndListLimit() throws Exception {
        UUID userId = insertUser(uniqueEmail());
        String token = token(userId);

        mockMvc.perform(post("/v1/goals")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":" ","targetAmount":0,"currency":"rub",
                                 "targetDate":"%s"}
                                """.formatted(LocalDate.now(ZoneOffset.UTC).minusDays(1))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors").isArray())
                .andExpect(jsonPath("$.errors[0].field").isNotEmpty());

        mockMvc.perform(get("/v1/goals")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .param("limit", "0"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/v1/goals")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .param("limit", "201"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @Story("Пополнение цели")
    @DisplayName("Пополнение идемпотентно, конфликты и отсутствие цели дают 409/404")
    @Severity(SeverityLevel.BLOCKER)
    void contributesIdempotentlyAndHandlesConflicts() throws Exception {
        UUID userId = insertUser(uniqueEmail());
        String token = token(userId);
        String goalId = createGoal(token);
        String key = "key-" + UUID.randomUUID();
        String body = """
                {"amount":100.00,"note":"first"}
                """;

        mockMvc.perform(post("/v1/goals/" + goalId + "/contributions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.contribution.amount").value(100.00))
                .andExpect(jsonPath("$.goal.savedAmount").value(100.00));

        mockMvc.perform(post("/v1/goals/" + goalId + "/contributions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.goal.savedAmount").value(100.00));

        mockMvc.perform(post("/v1/goals/" + goalId + "/contributions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"amount":200.00,"note":"first"}
                                """))
                .andExpect(status().isConflict());

        mockMvc.perform(post("/v1/goals/" + goalId + "/contributions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .header("Idempotency-Key", " ")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"amount":1.00}
                                """))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/v1/goals/" + UUID.randomUUID() + "/contributions")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .header("Idempotency-Key", "key-" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"amount":1.00}
                                """))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/v1/goals/" + UUID.randomUUID())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isNotFound());
    }

    private String createGoal(String token) throws Exception {
        MvcResult result = mockMvc.perform(post("/v1/goals")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"Цель","targetAmount":1000.00,"currency":"RUB",
                                 "targetDate":"%s"}
                                """.formatted(LocalDate.now(ZoneOffset.UTC).plusMonths(6))))
                .andExpect(status().isCreated())
                .andReturn();
        return json.readTree(result.getResponse().getContentAsString())
                .get("id")
                .asString();
    }

    private String token(UUID userId) {
        return jwtService.generateAccessToken(userId);
    }

    private static String uniqueEmail() {
        return "goal-api-" + UUID.randomUUID() + "@example.com";
    }
}
