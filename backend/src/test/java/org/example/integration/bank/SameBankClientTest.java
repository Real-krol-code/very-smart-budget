package org.example.integration.bank;

import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import io.qameta.allure.Story;
import com.sun.net.httpserver.HttpServer;
import org.example.integration.bank.BankDtos.BankPage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.YearMonth;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Epic("Банковские операции")
@Feature("Клиент Same Bank API")
class SameBankClientTest {

    private HttpServer server;
    private final AtomicReference<String> mode = new AtomicReference<>("success");
    private final AtomicReference<URI> lastUri = new AtomicReference<>();
    private final AtomicReference<String> lastToken = new AtomicReference<>();

    @BeforeEach
    void startServer() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            try (exchange) {
                lastUri.set(exchange.getRequestURI());
                lastToken.set(exchange.getRequestHeaders().getFirst("X-Service-Token"));
                String current = mode.get();
                if ("error".equals(current)) {
                    byte[] body = "bank failure".getBytes(StandardCharsets.UTF_8);
                    exchange.sendResponseHeaders(500, body.length);
                    try (OutputStream out = exchange.getResponseBody()) {
                        out.write(body);
                    }
                    return;
                }
                if ("empty".equals(current)) {
                    exchange.sendResponseHeaders(200, -1);
                    return;
                }
                if ("invalid".equals(current)) {
                    byte[] body = "not json".getBytes(StandardCharsets.UTF_8);
                    exchange.getResponseHeaders().add("Content-Type", "application/json");
                    exchange.sendResponseHeaders(200, body.length);
                    try (OutputStream out = exchange.getResponseBody()) {
                        out.write(body);
                    }
                    return;
                }
                byte[] body = """
                        {"items":[{"id":"ext-1","amount":10.50,"currency":"RUB",
                        "type":"EXPENSE","merchantName":"Shop","mcc":"5411",
                        "description":"desc","occurredAt":"2026-11-15T10:00:00Z",
                        "status":"POSTED"}],"nextCursor":null}
                        """.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, body.length);
                try (OutputStream out = exchange.getResponseBody()) {
                    out.write(body);
                }
            }
        });
        server.start();
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    @Test
    @Story("Клиент Same Bank API")
    @DisplayName("Запрос содержит месяц, лимит и сервисный токен, а ответ разбирается в BankPage")
    @Severity(SeverityLevel.CRITICAL)
    void fetchesFirstPage() {
        SameBankClient client = client(server.getAddress().getPort());

        BankPage page = client.fetchPage("user-1", YearMonth.of(2026, 11), null);

        assertNotNull(page);
        assertEquals(1, page.items().size());
        assertEquals("ext-1", page.items().getFirst().id());
        assertNull(page.nextCursor());
        assertEquals("/v1/clients/finance-backend/users/user-1/transactions", lastUri.get().getPath());
        String query = lastUri.get().getQuery();
        assertTrue(query.contains("month=2026-11"), query);
        assertTrue(query.contains("limit=50"), query);
        assertTrue(!query.contains("cursor="), query);
        assertEquals("service-token", lastToken.get());
    }

    @Test
    @Story("Клиент Same Bank API")
    @DisplayName("Непустой курсор передаётся в query-параметрах")
    @Severity(SeverityLevel.CRITICAL)
    void sendsCursorWhenPresent() {
        SameBankClient client = client(server.getAddress().getPort());

        client.fetchPage("user-1", YearMonth.of(2026, 11), "next-page");

        assertTrue(lastUri.get().getQuery().contains("cursor=next-page"), lastUri.get().toString());
    }

    @Test
    @Story("Клиент Same Bank API")
    @DisplayName("HTTP-ошибка банка преобразуется в BankApiException с кодом и телом ответа")
    @Severity(SeverityLevel.NORMAL)
    void wrapsHttpError() {
        mode.set("error");
        SameBankClient client = client(server.getAddress().getPort());

        SameBankClient.BankApiException exception = assertThrows(
                SameBankClient.BankApiException.class,
                () -> client.fetchPage("user-1", YearMonth.of(2026, 11), null)
        );

        assertTrue(exception.getMessage().startsWith("HTTP " + 500), exception.getMessage());
        assertTrue(exception.getMessage().contains("bank failure"), exception.getMessage());
    }

    @Test
    @Story("Клиент Same Bank API")
    @DisplayName("Сетевая ошибка преобразуется в BankApiException")
    @Severity(SeverityLevel.NORMAL)
    void wrapsNetworkError() throws Exception {
        int port;
        try (ServerSocket socket = new ServerSocket(0)) {
            port = socket.getLocalPort();
        }
        SameBankClient client = client(port);

        SameBankClient.BankApiException exception = assertThrows(
                SameBankClient.BankApiException.class,
                () -> client.fetchPage("user-1", YearMonth.of(2026, 11), null)
        );

        assertTrue(exception.getMessage().startsWith("network error:"), exception.getMessage());
    }

    @Test
    @Story("Клиент Same Bank API")
    @DisplayName("Пустой ответ возвращает null")
    @Severity(SeverityLevel.NORMAL)
    void returnsNullForEmptyResponse() {
        mode.set("empty");
        SameBankClient client = client(server.getAddress().getPort());

        assertNull(client.fetchPage("user-1", YearMonth.of(2026, 11), null));
    }

    @Test
    @Story("Клиент Same Bank API")
    @DisplayName("Некорректный JSON отклоняется ошибкой преобразования")
    @Severity(SeverityLevel.NORMAL)
    void rejectsInvalidJson() {
        mode.set("invalid");
        SameBankClient client = client(server.getAddress().getPort());

        assertThrows(
                org.springframework.web.client.RestClientException.class,
                () -> client.fetchPage("user-1", YearMonth.of(2026, 11), null)
        );
    }

    private SameBankClient client(int port) {
        return new SameBankClient(new SameBankProperties(
                "http://127.0.0.1:" + port,
                "service-token",
                50,
                "finance-backend"
        ));
    }
}
