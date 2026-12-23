package org.example.notification.push;

import com.sun.net.httpserver.HttpServer;
import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import io.qameta.allure.Story;
import org.example.notification.Notification;
import org.example.notification.push.PushOutboxRepository.Job;
import org.example.notification.push.PushOutboxRepository.Push;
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
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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
    private final CountDownLatch hangStarted = new CountDownLatch(1);
    private final CountDownLatch hangRelease = new CountDownLatch(1);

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
            } else if ("badRetryAfter".equals(mode)) {
                status = 500;
                exchange.getResponseHeaders().add("Retry-After", "not-a-number");
                body = "{}";
            } else if ("longRetryAfter".equals(mode)) {
                status = 429;
                exchange.getResponseHeaders().add("Retry-After", "90000");
                body = "{}";
            } else if ("invalidJson".equals(mode)) {
                body = "not-json";
            } else if ("wrongStatus".equals(mode)) {
                body = "{\"status\":\"REJECTED\",\"notificationId\":\""
                        + notificationId.get()
                        + "\",\"deliveryRequestId\":\"delivery-1\"}";
            } else if ("blankDeliveryId".equals(mode)) {
                body = "{\"status\":\"ACCEPTED\",\"notificationId\":\""
                        + notificationId.get()
                        + "\",\"deliveryRequestId\":\"\"}";
            } else if ("longDeliveryId".equals(mode)) {
                body = "{\"status\":\"ACCEPTED\",\"notificationId\":\""
                        + notificationId.get()
                        + "\",\"deliveryRequestId\":\"" + "x".repeat(129) + "\"}";
            } else if ("timeout".equals(mode)) {
                sleep(Duration.ofMillis(6_500));
                body = acceptedBody(notificationId.get());
            } else if ("hang".equals(mode)) {
                hangStarted.countDown();
                try {
                    hangRelease.await(10, TimeUnit.SECONDS);
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                }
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
        hangRelease.countDown();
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

    @Test
    @Story("Конфигурация")
    @DisplayName("Пустой token или URI без хоста отклоняются при создании воркера")
    @Severity(SeverityLevel.NORMAL)
    void rejectsInvalidConfiguration() {
        org.junit.jupiter.api.Assertions.assertThrows(
                IllegalArgumentException.class,
                () -> new PushWorker(outbox, "http://127.0.0.1:8082", " ")
        );
        org.junit.jupiter.api.Assertions.assertThrows(
                IllegalArgumentException.class,
                () -> new PushWorker(outbox, "no-host", "token")
        );
    }

    @Test
    @Story("Отсутствие задач")
    @DisplayName("Пустая очередь не запускает отправку")
    @Severity(SeverityLevel.NORMAL)
    void doesNothingWithEmptyQueue() {
        when(outbox.claim()).thenReturn(Optional.empty());

        worker().dispatch();

        verify(outbox).expire();
        verify(outbox, times(1)).claim();
        verify(outbox, org.mockito.Mockito.never()).finish(
                org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.anyLong()
        );
        assertEquals(0, requests.get());
    }

    @Test
    @Story("Ограничение пакета")
    @DisplayName("За один запуск обрабатывается не более 20 заданий")
    @Severity(SeverityLevel.CRITICAL)
    void processesAtMostBatchSizeJobs() {
        UUID id = UUID.randomUUID();
        notificationId.set(id.toString());
        var job = job(id, "recipient-1", "LIMIT_80", "text", 1);
        when(outbox.claim()).thenReturn(Optional.of(job));

        worker().dispatch();

        verify(outbox, times(20)).claim();
        verify(outbox, times(20)).finish(eq(job), eq("delivery-1"), isNull(), eq(0L));
        assertEquals(20, requests.get());
    }

    @Test
    @Story("Остановка воркера")
    @DisplayName("Прерванный поток не забирает задания из очереди")
    @Severity(SeverityLevel.NORMAL)
    void interruptedThreadDoesNotClaimJobs() {
        Thread.currentThread().interrupt();
        try {
            worker().dispatch();
        } finally {
            Thread.interrupted();
        }

        verify(outbox).expire();
        verify(outbox, org.mockito.Mockito.never()).claim();
    }

    @Test
    @Story("Повторные попытки")
    @DisplayName("Некорректный Retry-After трактуется как ноль секунд")
    @Severity(SeverityLevel.NORMAL)
    void treatsInvalidRetryAfterAsZero() {
        UUID id = UUID.randomUUID();
        notificationId.set(id.toString());
        behavior.set("badRetryAfter");
        var job = job(id, "recipient-1", "LIMIT_80", "text", 1);
        when(outbox.claim()).thenReturn(Optional.of(job), Optional.empty());

        worker().dispatch();

        verify(outbox).finish(eq(job), isNull(), eq("HTTP_500"), eq(1L));
    }

    @Test
    @Story("Повторные попытки")
    @DisplayName("Retry-After за пределом окна доставки не создаёт повтор")
    @Severity(SeverityLevel.NORMAL)
    void ignoresRetryAfterOutsideDeliveryWindow() {
        UUID id = UUID.randomUUID();
        notificationId.set(id.toString());
        behavior.set("longRetryAfter");
        var job = job(id, "recipient-1", "LIMIT_80", "text", 1);
        when(outbox.claim()).thenReturn(Optional.of(job), Optional.empty());

        worker().dispatch();

        verify(outbox).finish(eq(job), isNull(), eq("HTTP_429"), eq(0L));
    }

    @Test
    @Story("Некорректный ответ")
    @DisplayName("Статус ACCEPTED с неверным status помечается INVALID_ACK")
    @Severity(SeverityLevel.NORMAL)
    void rejectsNonAcceptedStatus() {
        UUID id = UUID.randomUUID();
        notificationId.set(id.toString());
        behavior.set("wrongStatus");
        var job = job(id, "recipient-1", "LIMIT_80", "text", 1);
        when(outbox.claim()).thenReturn(Optional.of(job), Optional.empty());

        worker().dispatch();

        verify(outbox).finish(eq(job), isNull(), eq("INVALID_ACK"), eq(0L));
    }

    @Test
    @Story("Некорректный ответ")
    @DisplayName("Пустой deliveryRequestId помечается INVALID_ACK")
    @Severity(SeverityLevel.NORMAL)
    void rejectsBlankDeliveryRequestId() {
        UUID id = UUID.randomUUID();
        notificationId.set(id.toString());
        behavior.set("blankDeliveryId");
        var job = job(id, "recipient-1", "LIMIT_80", "text", 1);
        when(outbox.claim()).thenReturn(Optional.of(job), Optional.empty());

        worker().dispatch();

        verify(outbox).finish(eq(job), isNull(), eq("INVALID_ACK"), eq(0L));
    }

    @Test
    @Story("Некорректный ответ")
    @DisplayName("Слишком длинный deliveryRequestId помечается INVALID_ACK")
    @Severity(SeverityLevel.NORMAL)
    void rejectsTooLongDeliveryRequestId() {
        UUID id = UUID.randomUUID();
        notificationId.set(id.toString());
        behavior.set("longDeliveryId");
        var job = job(id, "recipient-1", "LIMIT_80", "text", 1);
        when(outbox.claim()).thenReturn(Optional.of(job), Optional.empty());

        worker().dispatch();

        verify(outbox).finish(eq(job), isNull(), eq("INVALID_ACK"), eq(0L));
    }

    @Test
    @Story("Некорректный ответ")
    @DisplayName("Невалидный JSON в 202-ответе помечается INVALID_ACK")
    @Severity(SeverityLevel.NORMAL)
    void rejectsMalformedAcknowledgementJson() {
        UUID id = UUID.randomUUID();
        notificationId.set(id.toString());
        behavior.set("invalidJson");
        var job = job(id, "recipient-1", "LIMIT_80", "text", 1);
        when(outbox.claim()).thenReturn(Optional.of(job), Optional.empty());

        worker().dispatch();

        verify(outbox).finish(eq(job), isNull(), eq("INVALID_ACK"), eq(0L));
    }

    @Test
    @Story("Прерывание")
    @DisplayName("Прерванный HTTP-запрос сохраняется как INTERRUPTED")
    @Severity(SeverityLevel.NORMAL)
    void recordsInterruptedRequest() throws Exception {
        UUID id = UUID.randomUUID();
        notificationId.set(id.toString());
        behavior.set("hang");
        var job = job(id, "recipient-1", "LIMIT_80", "text", 1);
        when(outbox.claim()).thenReturn(Optional.of(job), Optional.empty());

        Thread thread = new Thread(() -> worker().dispatch(), "push-worker-test");
        thread.start();
        try {
            assertTrue(hangStarted.await(5, TimeUnit.SECONDS));
            thread.interrupt();
            thread.join(5_000);
            assertFalse(thread.isAlive());
        } finally {
            hangRelease.countDown();
        }

        verify(outbox).finish(eq(job), isNull(), eq("INTERRUPTED"), eq(1L));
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
