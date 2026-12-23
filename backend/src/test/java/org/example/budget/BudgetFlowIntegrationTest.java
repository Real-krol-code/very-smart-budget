package org.example.budget;

import com.sun.net.httpserver.HttpServer;
import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import io.qameta.allure.Story;
import org.example.FinanceApplication;
import org.example.auth.security.JwtService;
import org.example.budget.OperationClassifier;
import org.example.integration.bank.BankDtos.BankTransactionDto;
import org.example.notification.push.PushOutboxRepository;
import org.example.notification.push.PushWorker;
import org.example.transaction.CategoryAssignmentService;
import org.example.transaction.sync.TransactionImportService;
import org.junit.jupiter.api.*;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

@Tag("integration")
@Epic("Бюджеты и операции")
@Feature("Сквозные сценарии бюджета")
class BudgetFlowIntegrationTest {
    /**
     * По умолчанию тест сам поднимает PostgreSQL в Testcontainers. Если на стенде
     * (например, при демонстрации) уже есть БД, можно передать BUDGET_TEST_DB_URL/
     * BUDGET_TEST_DB_USER/BUDGET_TEST_DB_PASSWORD — тогда контейнер не запускается.
     */
    private static final String EXTERNAL_URL = System.getenv("BUDGET_TEST_DB_URL");
    private static final PostgreSQLContainer DATABASE = EXTERNAL_URL == null
            ? new PostgreSQLContainer(DockerImageName.parse("postgres:16-alpine"))
            .withDatabaseName("budget_test")
            .withUsername("budget_test")
            .withPassword("budget_test_password")
            : null;

    static {
        if (DATABASE != null) {
            DATABASE.start();
        }
    }

    private static ConfigurableApplicationContext app;
    private static JdbcClient jdbc;
    private static final HttpClient http = HttpClient.newHttpClient();
    private static final JsonMapper json = JsonMapper.builder().build();
    private static final YearMonth month = YearMonth.now(ZoneOffset.UTC);
    private final UUID user = UUID.randomUUID();
    private final UUID other = UUID.randomUUID();
    private final UUID bank = UUID.randomUUID();
    private UUID food;
    private UUID taxi;

    @BeforeAll
    static void start() {
        var key = new byte[32];
        new SecureRandom().nextBytes(key);
        app = new SpringApplicationBuilder(FinanceApplication.class).run(
                "--server.address=127.0.0.1", "--server.port=0", "--app.time-zone=UTC",
                "--sync.cron=-", "--app.bootstrap.enabled=false", "--app.push.enabled=false",
                "--app.jwt.secret-base64=" + Base64.getEncoder().encodeToString(key),
                "--spring.datasource.url=" + dbUrl(),
                "--spring.datasource.username=" + dbUser(),
                "--spring.datasource.password=" + dbPassword());
        jdbc = app.getBean(JdbcClient.class);
    }

    private static String dbUrl() {
        return EXTERNAL_URL != null ? EXTERNAL_URL : DATABASE.getJdbcUrl();
    }

    private static String dbUser() {
        return EXTERNAL_URL != null
                ? requiredEnv("BUDGET_TEST_DB_USER")
                : DATABASE.getUsername();
    }

    private static String dbPassword() {
        return EXTERNAL_URL != null
                ? requiredEnv("BUDGET_TEST_DB_PASSWORD")
                : DATABASE.getPassword();
    }

    private static String requiredEnv(String name) {
        String value = System.getenv(name);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException(name + " обязателен при заданном BUDGET_TEST_DB_URL");
        }
        return value;
    }

    @AfterAll
    static void stop() {
        if (app != null) app.close();
    }

    @BeforeEach
    void seed() {
        for (UUID id : List.of(user, other)) {
            jdbc.sql("INSERT INTO users (id,email,password_hash) VALUES (?,?,'unused')")
                    .params(id, id + "@example.test").update();
        }
        jdbc.sql("""
                INSERT INTO bank_connections (id,user_id,provider_code,external_user_id,
                                              external_account_id,connection_status)
                VALUES (?,?,'TEST',?,?,'ACTIVE')
                """).params(bank, user, user.toString(), bank.toString()).update();
        food = category(user, "Food");
        taxi = category(user, "Taxi");
    }

    private UUID category(UUID owner, String name) {
        return jdbc.sql("""
                INSERT INTO categories (user_id,name,category_type)
                VALUES (?,?,'EXPENSE') RETURNING id
                """).params(owner, name).query(UUID.class).single();
    }

    private void rule(UUID category, String type, String value, int priority) {
        jdbc.sql("""
                INSERT INTO transaction_classification_rules
                    (user_id,name,category_id,match_type,match_value,priority)
                VALUES (?,?,?,?,?,?)
                """).params(user, type, category, type, value, priority).update();
    }

    private JsonNode request(UUID owner, String method, String path, String body, int expected) throws Exception {
        return request(owner, method, path, body, expected, UUID.randomUUID().toString());
    }

    private JsonNode request(UUID owner, String method, String path, String body,
                             int expected, String key) throws Exception {
        var url = "http://127.0.0.1:" + app.getEnvironment().getProperty("local.server.port") + "/v1" + path;
        var builder = HttpRequest.newBuilder(URI.create(url)).header("Content-Type", "application/json");
        if (owner != null) {
            builder.header("Authorization", "Bearer " + app.getBean(JwtService.class).generateAccessToken(owner));
        }
        if ("POST".equals(method) && key != null) builder.header("Idempotency-Key", key);
        var response = http.send(builder.method(method, HttpRequest.BodyPublishers.ofString(body)).build(),
                HttpResponse.BodyHandlers.ofString());
        assertEquals(expected, response.statusCode(), path + " " + response.body());
        if (expected == 201) {
            assertTrue(response.headers().firstValue("Content-Type").orElse("").startsWith("application/json"));
        }
        return json.readTree(response.body());
    }

    private JsonNode get(String path) throws Exception {
        return request(user, "GET", path, "", 200);
    }

    private JsonNode budget() throws Exception {
        return request(user, "POST", "/budgets", """
                {"month":"%s","plannedIncomeMinor":20000,"allocations":[
                {"categoryId":"%s","shareBasisPoints":5000},{"categoryId":"%s","shareBasisPoints":5000}]}
                """.formatted(month, food, taxi), 201);
    }

    private BankTransactionDto operation(int rubles, String shop, String mcc, String description) {
        return new BankTransactionDto(UUID.randomUUID().toString(), BigDecimal.valueOf(rubles),
                "RUB", "EXPENSE", shop, mcc, description, month.atDay(10).atTime(12, 0)
                .atOffset(ZoneOffset.UTC), "POSTED");
    }

    private UUID add(BankTransactionDto op) {
        assertEquals(TransactionImportService.Outcome.INSERTED,
                app.getBean(TransactionImportService.class).importOne(user, bank, op));
        return jdbc.sql("SELECT id FROM transactions WHERE user_id = ? AND external_transaction_id = ?")
                .params(user, op.id()).query(UUID.class).single();
    }

    private JsonNode move(UUID actor, UUID tx, UUID target, long version, int status) throws Exception {
        return request(actor, "PUT", "/transactions/" + tx + "/category",
                "{\"categoryId\":\"" + target + "\",\"version\":" + version + "}", status);
    }

    private static String categoryIdOf(JsonNode tx) {
        JsonNode c = tx.get("category");
        return c == null || c.isNull() ? null : c.get("id").asString();
    }

    @Test
    @DisplayName("Ручные операции видны в списке, расход учитывается в лимите ровно один раз")
    void manualOperationsAffectBudgetAndAreIsolated() throws Exception {
        budget();
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        String expense = """
                {"type":"EXPENSE","date":"%s","amountMinor":8000,"description":"Lunch","categoryId":"%s"}
                """.formatted(today, food);
        String key = UUID.randomUUID().toString();
        var saved = request(user, "POST", "/transactions", expense, 201, key);
        String id = saved.get("id").asString();
        assertEquals("DEBIT", saved.get("direction").asString());
        assertEquals(8000, saved.get("amountMinor").asInt());
        assertEquals("MANUAL", jdbc.sql("SELECT transaction_source FROM transactions WHERE id = ?")
                .param(UUID.fromString(id)).query(String.class).single());
        assertEquals(id, request(user, "POST", "/transactions", expense, 201, key).get("id").asString());
        request(user, "POST", "/transactions", expense.replace("8000", "8001"), 409, key);
        request(user, "POST", "/transactions",
                expense.replace(food.toString(), category(other, "Private").toString()), 422);
        request(other, "GET", "/transactions/" + id, "", 404);
        assertEquals(id, get("/transactions?month=" + month)
                .at("/items/0/id").asString());

        request(user, "POST", "/transactions", """
                {"type":"INCOME","date":"%s","amountMinor":20000,"description":"Salary"}
                """.formatted(today), 201);
        request(user, "POST", "/transactions", """
                {"type":"EXPENSE","date":"%s","amountMinor":125,"description":"Coffee"}
                """.formatted(today), 201);
        request(user, "POST", "/transactions", expense.replace(today.toString(), today.plusDays(1).toString()), 422);

        assertEquals(8125, get("/dashboard?month=" + month).get("totalSpentMinor").asInt());
        assertEquals(125, get("/dashboard?month=" + month).get("uncategorizedSpentMinor").asInt());
        assertEquals("LIMIT_80", get("/notifications").at("/items/0/type").asString());
        assertEquals(1, get("/notifications").get("items").size());
    }

    @Test
    @DisplayName("Некорректные данные ручной операции отклоняются без записи")
    void rejectsInvalidManualOperations() throws Exception {
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        String expense = """
                {"type":"EXPENSE","date":"%s","amountMinor":8000,"description":"Lunch","categoryId":"%s"}
                """.formatted(today, food);
        for (String key : new String[]{null, "", "a".repeat(129)}) {
            assertEquals("INVALID_IDEMPOTENCY_KEY",
                    request(user, "POST", "/transactions", expense, 400, key)
                            .at("/details/0/reason").asString());
        }
        assertEquals("INVALID_TRANSACTION_DATE",
                request(user, "POST", "/transactions", expense.replace(today.toString(), "0000-01-01"), 422)
                        .at("/details/0/reason").asString());
        assertEquals("CATEGORY_UNAVAILABLE",
                request(user, "POST", "/transactions", expense.replace("EXPENSE", "INCOME"), 422)
                        .at("/details/0/reason").asString());
        assertTrue(get("/transactions?month=" + month).get("items").isEmpty());
    }

    @Test
    @Story("Импорт и категоризация")
    @DisplayName("Импорт, смена категории и снапшоты после удаления категорий")
    @Severity(SeverityLevel.BLOCKER)
    void importMoveAndReadSnapshotsAfterDeletion() throws Exception {
        budget();
        rule(food, "MERCHANT_EQUALS", "Market", 50);
        rule(taxi, "MCC_EQUALS", "5411", 1);
        var op = operation(80, "  MARKET ", "5411", "Products");
        var tx = add(op);
        assertEquals(TransactionImportService.Outcome.UNCHANGED,
                app.getBean(TransactionImportService.class).importOne(user, bank, op));
        assertEquals(food.toString(), categoryIdOf(get("/transactions/" + tx)));
        assertEquals("LIMIT_80", get("/notifications").at("/items/0/type").asString());
        move(other, tx, taxi, 2, 404);
        move(user, tx, category(other, "Private"), 2, 422);
        move(user, tx, taxi, 1, 409);
        var change = move(user, tx, taxi, 2, 200);
        assertEquals(3, change.at("/transaction/version").asInt());
        assertEquals(2, change.get("affectedCategories").size());
        for (var item : change.get("affectedCategories")) {
            boolean old = item.get("categoryId").asString().equals(food.toString());
            assertEquals(old ? 0 : 8000, item.get("spentMinor").asInt());
            assertEquals(old ? 10000 : 2000, item.get("remainingMinor").asInt());
        }
        assertEquals(0, move(user, tx, taxi, 3, 200).get("affectedCategories").size());
        assertEquals(2, get("/notifications").get("items").size());
        var history = get("/history").get("items");
        assertEquals(1, history.size());
        assertEquals(3, history.get(0).size());
        var path = "/history/" + history.get(0).get("id").asString();
        request(other, "GET", path, "", 404);
        assertEquals("/v1/transactions/" + tx, get(path).get("objectUrl").asString());
        jdbc.sql("UPDATE categories SET name = 'Renamed' WHERE id = ?").param(food).update();
        jdbc.sql("DELETE FROM transactions WHERE id = ? AND user_id = ?").params(tx, user).update();
        var event = get(path);
        assertEquals("Food", event.at("/previousCategory/name").asString());
        assertEquals("Taxi", event.at("/newCategory/name").asString());
        assertEquals(user.toString(), event.at("/initiator/id").asString());
        assertTrue(event.get("objectUrl").isNull());
        assertEquals(1, get("/transactions/" + tx + "/history").get("items").size());
        request(other, "GET", "/transactions/" + tx + "/history", "", 404);
    }

    @Test
    @Story("Автоклассификация")
    @DisplayName("Правила учитывают порядок, доступность категорий и ручные правки")
    @Severity(SeverityLevel.CRITICAL)
    void rulesRespectOrderAvailabilityAndManualEdits() throws Exception {
        rule(food, "DESCRIPTION_CONTAINS", "  Dinner ", 1);
        rule(taxi, "MCC_EQUALS", "5812", 100);
        rule(food, "MERCHANT_EQUALS", "Cafe", 1);
        rule(taxi, "MERCHANT_EQUALS", "Cafe", 2);
        var shop = add(operation(1, "CAFE", "5812", "Dinner"));
        var mcc = add(operation(1, "Cafe City", "5812", "dinner"));
        var keyword = add(operation(1, null, null, "late DINNER at home"));
        assertEquals(food.toString(), categoryIdOf(get("/transactions/" + shop)));
        assertEquals(taxi.toString(), categoryIdOf(get("/transactions/" + mcc)));
        assertEquals(food.toString(), categoryIdOf(get("/transactions/" + keyword)));

        var income = add(new BankTransactionDto(UUID.randomUUID().toString(), BigDecimal.TEN, "RUB",
                "INCOME", "Cafe", "5812", "Dinner", month.atDay(8).atTime(10, 0)
                .atOffset(ZoneOffset.UTC), "POSTED"));
        assertTrue(get("/transactions/" + income).get("category").isNull());

        var noMatch = add(operation(5, "Other", null, "None"));
        assertTrue(get("/transactions/" + noMatch).get("category").isNull());
        move(user, noMatch, taxi, 1, 200);
        rule(food, "MERCHANT_EQUALS", "Other", 1);
        var service = app.getBean(CategoryAssignmentService.class);
        assertEquals(OperationClassifier.Status.NO_MATCH, service.automatic(user, noMatch, 1));
        assertEquals(taxi.toString(), categoryIdOf(get("/transactions/" + noMatch)));

        jdbc.sql("UPDATE categories SET is_active = false WHERE id = ?").param(food).update();
        var blocked = operation(4, "Cafe", "5812", "Dinner");
        assertEquals(TransactionImportService.Outcome.CLASSIFICATION_FAILED,
                app.getBean(TransactionImportService.class).importOne(user, bank, blocked));
        assertEquals(400, get("/dashboard").get("uncategorizedSpentMinor").asInt());
        move(user, noMatch, food, 2, 422);
    }

    @Test
    @Story("Дашборд")
    @DisplayName("Дашборд учитывает только POSTED-расходы и пустые месяцы")
    @Severity(SeverityLevel.CRITICAL)
    void dashboardCountsOnlyPostedExpensesAndHandlesEmptyMonths() throws Exception {
        request(null, "GET", "/dashboard", "", 401);
        request(user, "GET", "/dashboard?month=2026-13", "", 400);
        var empty = get("/dashboard?month=" + month.minusMonths(1));
        assertTrue(empty.get("budget").isNull());
        assertEquals(0, empty.get("topExpenses").size());
        assertEquals(0, empty.get("totalSpentMinor").asInt());

        rule(food, "MCC_EQUALS", "1234", 1);
        for (int i = 1; i <= 12; i++) {
            add(operation(i, null, i == 1 ? "1234" : null, "test"));
        }
        var time = month.atDay(10).atTime(10, 0).atOffset(ZoneOffset.UTC);
        jdbc.sql("""
                INSERT INTO transactions(user_id,amount,currency_code,transaction_type,
                                         occurred_at,transaction_source,transaction_status)
                VALUES (?,100,'RUB','INCOME',?,'MANUAL','POSTED'),
                       (?,200,'RUB','EXPENSE',?,'MANUAL','REVERSED'),
                       (?,300,'RUB','EXPENSE',?,'MANUAL','POSTED')
                """).params(user, time, user, time, other, time).update();
        var data = get("/dashboard?month=" + month);
        assertTrue(data.get("budget").isNull());
        assertEquals(7800, data.get("totalSpentMinor").asInt());
        assertEquals(7700, data.get("uncategorizedSpentMinor").asInt());
        assertEquals(10, data.get("topExpenses").size());
        assertEquals(1200, data.at("/topExpenses/0/amountMinor").asInt());
        assertEquals(300, data.at("/topExpenses/9/amountMinor").asInt());
        assertTrue(data.at("/topExpenses/0/category").isNull());
        assertTrue(data.at("/categories/0/usedBasisPoints").isNull());
        assertEquals(-100, data.at("/categories/0/remainingMinor").asInt());
        var id = budget().get("id").asString();
        assertEquals(id, get("/dashboard").at("/budget/id").asString());
    }

    @Test
    @Story("Лимитные уведомления")
    @DisplayName("Изменение бюджета создаёт уведомление только по старшему порогу")
    @Severity(SeverityLevel.CRITICAL)
    void budgetChangeTriggersOnlyHighestThresholdAndDoesNotDuplicate() throws Exception {
        rule(food, "MERCHANT_EQUALS", "shop", 1);
        var tx = add(operation(75, "shop", null, "purchase"));
        var id = budget().get("id").asString();
        assertEquals(0, get("/notifications").get("items").size());
        request(user, "PUT", "/budgets/" + id, """
                {"version":1,"plannedIncomeMinor":15000,"allocations":[
                {"categoryId":"%s","shareBasisPoints":5000},{"categoryId":"%s","shareBasisPoints":5000}]}
                """.formatted(food, taxi), 200);
        move(user, tx, taxi, 2, 200);
        move(user, tx, food, 3, 200);
        var events = get("/notifications").get("items");
        assertEquals(2, events.size());
        for (var event : events) {
            assertEquals("LIMIT_100", event.get("type").asString());
            String path = "/notifications/" + event.get("id").asString();
            request(other, "GET", path, "", 404);
            assertEquals(7500, get(path).get("limitMinor").asInt());
            assertEquals(7500, get(path).get("spentMinor").asInt());
        }
        var first = get("/history?limit=1");
        var cursor = first.get("nextCursor").asString();
        var second = get("/history?limit=1&cursor=" + cursor);
        assertNotEquals(first.at("/items/0/id"), second.at("/items/0/id"));
        assertTrue(second.get("nextCursor").isNull());
        request(other, "GET", "/history?limit=1&cursor=" + cursor, "", 400);
        request(user, "GET", "/notifications?limit=1&cursor=" + cursor, "", 400);
    }

    @Test
    @Story("Транзакционность")
    @DisplayName("Параллельные назначения и rollback атомарны")
    @Severity(SeverityLevel.CRITICAL)
    void parallelAssignmentsAndRollbackAreAtomic() throws Exception {
        budget();
        var first = add(operation(50, null, null, "one"));
        var second = add(operation(50, null, null, "two"));
        var service = app.getBean(CategoryAssignmentService.class);
        new TransactionTemplate(app.getBean(PlatformTransactionManager.class)).executeWithoutResult(status -> {
            service.manual(user, first, food, 1);
            service.manual(user, second, food, 1);
            assertEquals(1, queued());
            status.setRollbackOnly();
        });
        assertEquals(0, queued());
        assertEquals(0, get("/history").get("items").size());
        assertEquals(1, get("/transactions/" + first).get("version").asInt());
        try (var pool = Executors.newFixedThreadPool(2)) {
            var a = pool.submit(() -> move(user, first, food, 1, 200));
            var b = pool.submit(() -> move(user, second, food, 1, 200));
            a.get();
            b.get();
        }
        assertEquals(1, queued());
        assertEquals("LIMIT_100", get("/notifications").at("/items/0/type").asString());
        assertEquals(2, get("/history").get("items").size());
    }

    private int queued() {
        return jdbc.sql("""
                SELECT count(*) FROM notifications n JOIN notification_outbox o ON n.id = o.notification_id
                WHERE n.user_id = ?
                """).param(user).query(Integer.class).single();
    }


    @Test
    @Story("Конкурентность")
    @DisplayName("Ручная категория побеждает при ожидании блокировки классификатором")
    @Severity(SeverityLevel.NORMAL)
    void manualEditWinsWhileClassifierWaitsForRowLock() throws Exception {
        var tx = add(operation(100, "market", null, "expense"));
        rule(food, "MERCHANT_EQUALS", "market", 1);
        var service = app.getBean(CategoryAssignmentService.class);
        var transaction = new TransactionTemplate(app.getBean(PlatformTransactionManager.class));
        var started = new CountDownLatch(1);
        try (var pool = Executors.newSingleThreadExecutor()) {
            var auto = transaction.execute(status -> {
                service.manual(user, tx, taxi, 1);
                var result = pool.submit(() -> {
                    started.countDown();
                    return service.automatic(user, tx, 1);
                });
                try {
                    assertTrue(started.await(5, TimeUnit.SECONDS));
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException(ex);
                }
                return result;
            });
            assertEquals(OperationClassifier.Status.NO_MATCH, auto.get(10, TimeUnit.SECONDS));
        }
        var current = get("/transactions/" + tx);
        assertEquals(taxi.toString(), categoryIdOf(current));
        assertEquals(2, current.get("version").asInt());
        assertEquals(1, get("/history").get("items").size());
    }

    @Test
    @Story("Push-доставка")
    @DisplayName("Push повторяется с тем же payload, уведомление сохраняется без получателя")
    @Severity(SeverityLevel.CRITICAL)
    void pushRetriesWithSamePayloadAndMissingRecipientKeepsNotification() throws Exception {
        budget();
        rule(food, "MERCHANT_EQUALS", "store", 1);
        rule(taxi, "MCC_EQUALS", "4121", 1);
        add(operation(80, "store", null, "purchase"));
        var received = new CopyOnWriteArrayList<String>();
        var provider = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        provider.createContext("/v1/push-notifications", exchange -> {
            try (exchange) {
                var body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                var key = exchange.getRequestHeaders().getFirst("Idempotency-Key");
                if (!key.equals(json.readTree(body).get("notificationId").asString())
                        || !"Bearer local".equals(exchange.getRequestHeaders().getFirst("Authorization"))) {
                    exchange.sendResponseHeaders(401, -1);
                    return;
                }
                received.add(body);
                if (received.size() == 1) {
                    exchange.getResponseHeaders().set("Retry-After", "10");
                    exchange.sendResponseHeaders(429, -1);
                    return;
                }
                var answer = """
                        {"notificationId":"%s","status":"ACCEPTED","deliveryRequestId":"received"}
                        """.formatted(key).getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(202, answer.length);
                exchange.getResponseBody().write(answer);
            }
        });
        provider.start();
        try {
            var worker = new PushWorker(app.getBean(PushOutboxRepository.class), "http://127.0.0.1:" + provider.getAddress().getPort(), "local");
            jdbc.sql("INSERT INTO notification_recipients VALUES (?, 'test-user')").param(user).update();
            worker.dispatch();
            var id = UUID.fromString(get("/notifications").at("/items/0/id").asString());
            assertEquals(1, received.size());
            assertTrue(jdbc.sql("""
                    SELECT delivery_status = 'PENDING' AND next_attempt_at >= updated_at + interval '10 seconds'
                    FROM notification_outbox WHERE notification_id = ?
                    """).param(id).query(Boolean.class).single());
            jdbc.sql("DELETE FROM notification_recipients WHERE user_id = ?").param(user).update();
            jdbc.sql("UPDATE notification_outbox SET next_attempt_at = now() WHERE notification_id = ?")
                    .param(id).update();
            worker.dispatch();
            assertEquals(2, received.size());
            assertEquals(received.getFirst(), received.getLast());
            assertTrue(jdbc.sql("""
                    SELECT delivery_status = 'ACCEPTED' AND provider_request_id = 'received'
                    FROM notification_outbox WHERE notification_id = ?
                    """).param(id).query(Boolean.class).single());
            add(operation(100, null, "4121", "ride"));
            worker.dispatch();
            assertEquals(2, received.size());
            assertEquals(2, get("/notifications").get("items").size());
            assertEquals("NO_RECIPIENT", jdbc.sql("""
                    SELECT last_error FROM notification_outbox o JOIN notifications n ON n.id = o.notification_id
                    WHERE n.user_id = ? AND n.category_id = ? AND o.delivery_status = 'FAILED'
                    """).params(user, taxi).query(String.class).single());
        } finally {
            provider.stop(0);
        }
    }


    @Test
    @Story("Отказоустойчивость")
    @DisplayName("Ошибка сохранения уведомления не откатывает импорт операции")
    @Severity(SeverityLevel.CRITICAL)
    void failureToSaveNotificationPreservesOnlyTheImportedOperation() throws Exception {
        budget();
        rule(food, "MERCHANT_EQUALS", "shop", 1);
        var op = operation(100, "shop", null, "expense");
        var name = "block_insert_" + user.toString().replace("-", "");
        jdbc.sql("ALTER TABLE notifications ADD CONSTRAINT " + name +
                " CHECK (user_id <> '" + user + "'::uuid)").update();
        try {
            var result = app.getBean(TransactionImportService.class).importOne(user, bank, op);
            assertEquals(TransactionImportService.Outcome.CLASSIFICATION_FAILED, result);
            var tx = get("/transactions").at("/items/0");
            assertTrue(tx.get("category").isNull());
            assertEquals(1, tx.get("version").asInt());
            move(user, UUID.fromString(tx.get("id").asString()), food, 1, 500);
            assertEquals(0, get("/history").get("items").size());
            assertEquals(10000, get("/dashboard").get("uncategorizedSpentMinor").asInt());
            assertEquals(0, queued());
        } finally {
            jdbc.sql("ALTER TABLE notifications DROP CONSTRAINT " + name).update();
        }
    }

    @Test
    @Story("История категорий")
    @DisplayName("Снапшоты истории сохраняются после удаления категорий")
    @Severity(SeverityLevel.NORMAL)
    void categorySnapshotsSurviveDeletionOfBothCategories() throws Exception {
        var tx = add(operation(12, null, null, "one"));
        move(user, tx, food, 1, 200);
        move(user, tx, taxi, 2, 200);
        var events = get("/transactions/" + tx + "/history").get("items");
        var path = "/history/" + events.get(0).get("id").asString();
        jdbc.sql("DELETE FROM transactions WHERE user_id = ? AND id = ?").params(user, tx).update();
        jdbc.sql("DELETE FROM categories WHERE user_id = ?").param(user).update();
        var event = get(path);
        assertEquals("Food", event.at("/previousCategory/name").asString());
        assertEquals("Taxi", event.at("/newCategory/name").asString());
        assertTrue(event.get("objectUrl").isNull());
    }


    @Test
    @Story("Идемпотентность бюджета")
    @DisplayName("Повтор ключа возвращает исходный ответ, изменённый запрос отклоняется")
    @Severity(SeverityLevel.CRITICAL)
    void budgetReplayKeepsOriginalResponseAndRejectsChangedRequest() throws Exception {
        var key = UUID.randomUUID().toString();
        String body = """
                {"month":"%s","plannedIncomeMinor":1,"allocations":[
                {"categoryId":"%s","shareBasisPoints":10000}]}
                """.formatted(month, food);
        request(user, "POST", "/budgets", body, 400, null);
        var original = request(user, "POST", "/budgets", body, 201, key);
        assertEquals(1, original.get("version").asInt());
        assertEquals(1, original.at("/allocations/0/limitMinor").asInt());
        var path = "/budgets/" + original.get("id").asString();
        var update = """
                {"version":1,"plannedIncomeMinor":500,"allocations":[
                {"categoryId":"%s","shareBasisPoints":10000}]}
                """.formatted(taxi);
        var changed = request(user, "PUT", path, update, 200);
        assertEquals(2, changed.get("version").asInt());
        request(user, "PUT", path, update, 409);
        request(other, "PUT", path, update, 404);
        var replay = """
                {"allocations":[{"shareBasisPoints":10000,"categoryId":"%s"}],
                 "plannedIncomeMinor":1,"month":"%s"}
                """.formatted(food, month);
        assertEquals(original, request(user, "POST", "/budgets", replay, 201, key));
        var conflict = request(user, "POST", "/budgets", body.replace(food.toString(), taxi.toString()), 409, key);
        assertEquals("IDEMPOTENCY_CONFLICT", conflict.get("code").asString());
        assertEquals(changed, get(path));
    }

    @Test
    @Story("Валидация бюджета")
    @DisplayName("Некорректные запросы отклоняются до бизнес-правил")
    @Severity(SeverityLevel.CRITICAL)
    void budgetRejectsMalformedRequestsBeforeRunningBusinessRules() throws Exception {
        var valid = """
                {"month":"%s","plannedIncomeMinor":120,"allocations":[
                {"categoryId":"%s","shareBasisPoints":10000}]}
                """.formatted(month, food);
        for (String invalid : List.of(
                valid.replace(month.toString(), "0000-01"),
                valid.replace(month.toString(), "2026-13"),
                valid.replace(":120", ":0"),
                valid.replace(":120", ":1.5"),
                valid.replace(":120", ":\"120\""),
                valid.replace(":120", ":null"),
                valid.replace(":120", ":120,\"extra\":1"),
                valid.replace(":10000", ":10000,\"extra\":1"),
                valid.replace(":10000", ":10001"),
                valid.replace(",\"shareBasisPoints\":10000", ""),
                valid.replace(food.toString(), "bad-uuid"),
                valid.replace(food.toString(), "AAAAAAAAAAAAAAAAAAAAAA=="),
                valid.replace("[\n", "[null,\n"))) {
            var error = request(user, "POST", "/budgets", invalid, 400);
            assertEquals("INVALID_REQUEST", error.get("code").asString(), invalid);
        }
        var error = request(user, "POST", "/budgets", valid.replace(":10000", ":9999"), 422);
        assertEquals("SHARES_TOTAL_NOT_100_PERCENT", error.at("/details/0/reason").asString());
        assertTrue(get("/dashboard").get("budget").isNull());
    }

    @Test
    @Story("Валидация категории")
    @DisplayName("Некорректные categoryId и version не меняют операцию")
    @Severity(SeverityLevel.NORMAL)
    void invalidCategoryRequestsCannotModifyAnOperation() throws Exception {
        var tx = add(operation(12, null, null, "one"));
        String path = "/transactions/" + tx + "/category";
        request(user, "PUT", path, """
                {"categoryId":"AAAAAAAAAAAAAAAAAAAAAA==","version":1}
                """, 400);
        for (String version : List.of("0", "-1", "1.5", "\"1\"", "null", "1,\"reason\":\"extra\"")) {
            request(user, "PUT", path, """
                    {"categoryId":"%s","version":%s}
                    """.formatted(food, version), 400);
        }
        assertEquals(1, get("/transactions/" + tx).get("version").asInt());
        assertEquals(0, get("/history").get("items").size());
    }
}
