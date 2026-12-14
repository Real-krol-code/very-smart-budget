package org.example.notification;

import com.sun.net.httpserver.HttpServer;
import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import io.qameta.allure.Story;
import org.example.notification.PushOutboxRepository.Job;
import org.example.notification.PushOutboxRepository.Push;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Проверка обработки ответов Same Notification Service воркером push-очереди.
 *
 * <p>Сценарии повторов и ошибок воспроизводятся через HTTP-сервер-заглушку
 * и подменённый репозиторий outbox.</p>
 */
@Epic("Уведомления")
@Feature("Push-доставка")
class PushWorkerTest {

    private HttpServer server;
    private PushOutboxRepository outbox;
    private final AtomicReference<String> behavior = new AtomicReference<>("accepted");
    private final AtomicReference<String> notificationId = new AtomicReference<>();
    private final AtomicInteger requests = new AtomicInteger();
    private final AtomicReference<String> lastIdempotencyKey = new AtomicReference<>();
    private final AtomicReference<String> lastAuthorization = new AtomicReference<>();
    private final AtomicReference<String> lastBody = new AtomicReference<>();

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/push-notifications", exchange -> {
            requests.incrementAndGet();
            lastIdempotencyKey.set(exchange.getRequestHeaders().getFirst("Idempotency-Key"));
            lastAuthorization.set(exchange.getRequestHeaders().getFirst("Authorization"));
            lastBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));

            String mode = behavior.get();
            int status = 202;
            String body;
            if ("http500".equals(mode)) {
                status = 500;
                body = "{\"error\":\"boom\"}";
            } else if ("http429".equals(mode) || "http503".equals(mode)) {
                status = "http429".equals(mode) ? 429 : 503;
                exchange.getResponseHeaders().add("Retry-After", "7");
                body = "{\"error\":\"rate limited\"}";
            } else if ("http400".equals(mode)) {
                status = 400;
                body = "{}";
            } else if ("timeout".equals(mode)) {
                sleep(Duration.ofMillis(6_500));
                body = acceptedBody(notificationId.get());
            } else if ("invalidAck".equals(mode)) {
                body = acceptedBody(UUID.randomUUID().toString());
            } else {
                body = acceptedBody(notificationId.get());
            }

            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, bytes.length);
            try (OutputStream output = exchange.getResponseBody()) {
                output.write(bytes);
            }
        });
        server.start();
        outbox = mock(PushOutboxRepository.class);
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    @Test
    @Story("Успешная доставка")
    @DisplayName("Валидный 202 ACCEPTED отправляет payload и сохраняет deliveryRequestId")
    @Severity(SeverityLevel.BLOCKER)
    void acceptsValidAcknowledgementAndSendsNotificationPayload() {
        UUID id = UUID.randomUUID();
        notificationId.set(id.toString());
        var job = job(id, "recipient-1", "LIMIT_80", "text", 1);

        when(outbox.claim()).thenReturn(Optional.of(job), Optional.empty());

        worker().dispatch();

        verify(outbox, times(1)).finish(eq(job), eq("delivery-1"), isNull(), eq(0L));
        assertEquals(1, requests.get());
        assertEquals(id.toString(), lastIdempotencyKey.get());
        assertEquals("Bearer test-token", lastAuthorization.get());
        assertTrue(lastBody.get().contains("\"recipientId\":\"recipient-1\""));
        assertTrue(lastBody.get().contains("\"type\":\"LIMIT_80\""));
    }

    @Test
    @Story("Повторные попытки")
    @DisplayName("HTTP 500 переводит задание в повтор с задержкой 1 с")
    @Severity(SeverityLevel.CRITICAL)
    void retriesAfterHttp500() {
        UUID id = UUID.randomUUID();
        notificationId.set(id.toString());
        behavior.set("http500");
        var job = job(id, "recipient-1", "LIMIT_80", "text", 1);

        when(outbox.claim()).thenReturn(Optional.of(job), Optional.empty());

        worker().dispatch();

        verify(outbox).finish(eq(job), isNull(), eq("HTTP_500"), eq(1L));
    }

    @Test
    @Story("Повторные попытки")
    @DisplayName("HTTP 429 учитывает Retry-After")
    @Severity(SeverityLevel.CRITICAL)
    void honorsRetryAfterForHttp429() {
        UUID id = UUID.randomUUID();
        notificationId.set(id.toString());
        behavior.set("http429");
        var job = job(id, "recipient-1", "LIMIT_80", "text", 1);

        when(outbox.claim()).thenReturn(Optional.of(job), Optional.empty());

        worker().dispatch();

        verify(outbox).finish(eq(job), isNull(), eq("HTTP_429"), eq(7L));
    }

    @Test
    @Story("Повторные попытки")
    @DisplayName("HTTP 503 учитывает Retry-After")
    @Severity(SeverityLevel.CRITICAL)
    void honorsRetryAfterForHttp503() {
        UUID id = UUID.randomUUID();
        notificationId.set(id.toString());
        behavior.set("http503");
        var job = job(id, "recipient-1", "LIMIT_80", "text", 1);

        when(outbox.claim()).thenReturn(Optional.of(job), Optional.empty());

        worker().dispatch();

        verify(outbox).finish(eq(job), isNull(), eq("HTTP_503"), eq(7L));
    }

    @Test
    @Story("Терминальная ошибка")
    @DisplayName("HTTP 400 переводит задание в FAILED без повтора")
    @Severity(SeverityLevel.NORMAL)
    void marksHttp400AsFailed() {
        UUID id = UUID.randomUUID();
        notificationId.set(id.toString());
        behavior.set("http400");
        var job = job(id, "recipient-1", "LIMIT_80", "text", 1);

        when(outbox.claim()).thenReturn(Optional.of(job), Optional.empty());

        worker().dispatch();

        verify(outbox).finish(eq(job), isNull(), eq("HTTP_400"), eq(0L));
    }

    @Test
    @Story("Исчерпание попыток")
    @DisplayName("После MAX_ATTEMPTS задание больше не повторяется")
    @Severity(SeverityLevel.CRITICAL)
    void stopsRetryingWhenAttemptLimitIsReached() {
        UUID id = UUID.randomUUID();
        notificationId.set(id.toString());
        behavior.set("http500");
        var job = job(id, "recipient-1", "LIMIT_80", "text", PushOutboxRepository.MAX_ATTEMPTS);

        when(outbox.claim()).thenReturn(Optional.of(job), Optional.empty());

        worker().dispatch();

        verify(outbox).finish(eq(job), isNull(), eq("HTTP_500"), eq(0L));
    }

    @Test
    @Story("Некорректный ответ")
    @DisplayName("Неверный ACK помечается INVALID_ACK без повторов")
    @Severity(SeverityLevel.NORMAL)
    void marksInvalidAcknowledgementAsFailed() {
        UUID id = UUID.randomUUID();
        notificationId.set(id.toString());
        behavior.set("invalidAck");
        var job = job(id, "recipient-1", "LIMIT_80", "text", 1);

        when(outbox.claim()).thenReturn(Optional.of(job), Optional.empty());

        worker().dispatch();

        verify(outbox).finish(eq(job), isNull(), eq("INVALID_ACK"), eq(0L));
    }

    @Test
    @Story("Таймаут")
    @DisplayName("Таймаут внешнего сервиса обрабатывается как NETWORK_ERROR")
    @Severity(SeverityLevel.NORMAL)
    void treatsRequestTimeoutAsNetworkRetry() {
        UUID id = UUID.randomUUID();
        notificationId.set(id.toString());
        behavior.set("timeout");
        var job = job(id, "recipient-1", "LIMIT_80", "text", 1);

        when(outbox.claim()).thenReturn(Optional.of(job), Optional.empty());

        worker().dispatch();

        verify(outbox).finish(eq(job), isNull(), eq("NETWORK_ERROR"), eq(1L));
    }

    @Test
    @Story("Отсутствие получателя")
    @DisplayName("Без recipient_id push не отправляется")
    @Severity(SeverityLevel.NORMAL)
    void skipsDeliveryWhenRecipientIsMissing() {
        UUID id = UUID.randomUUID();
        notificationId.set(id.toString());
        var job = job(id, null, "LIMIT_80", "text", 1);

        when(outbox.claim()).thenReturn(Optional.of(job), Optional.empty());

        worker().dispatch();

        verify(outbox).finish(eq(job), isNull(), eq("NO_RECIPIENT"), eq(0L));
        assertEquals(0, requests.get());
    }

    private PushWorker worker() {
        return new PushWorker(outbox,
                "http://127.0.0.1:" + server.getAddress().getPort(),
                "test-token");
    }

    private static Job job(UUID notificationId, String recipient,
                           String type, String text, int attempt) {
        return new Job(new Push(notificationId, recipient, type, text), attempt);
    }

    private static String acceptedBody(String id) {
        return "{\"status\":\"ACCEPTED\",\"notificationId\":\"" + id
                + "\",\"deliveryRequestId\":\"delivery-1\"}";
    }

    private static void sleep(Duration duration) {
        try {
            Thread.sleep(duration.toMillis());
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(ex);
        }
    }
}
