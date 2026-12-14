package org.example.notification;

import com.sun.net.httpserver.HttpServer;
import org.example.notification.PushOutboxRepository.Job;
import org.example.notification.PushOutboxRepository.Push;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PushWorkerTest {

    private HttpServer server;
    private PushOutboxRepository outbox;
    private PushWorker worker;
    private volatile int status = 202;
    private volatile String body = "";
    private volatile String retryAfter = null;

    private final UUID id = UUID.randomUUID();
    private Job job(String recipient, int attempt) {
        return new Job(new Push(id, recipient, "LIMIT_80", "text"), attempt);
    }

    @BeforeEach
    void setUp() throws Exception {
        server = HttpServer.create(new InetSocketAddress(0), 0);
        server.createContext("/v1/push-notifications", exchange -> {
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            if (retryAfter != null) exchange.getResponseHeaders().add("Retry-After", retryAfter);
            exchange.sendResponseHeaders(status, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) { os.write(bytes); }
        });
        server.start();
        outbox = mock(PushOutboxRepository.class);
        worker = new PushWorker(outbox, "http://localhost:" + server.getAddress().getPort(), "token");
    }

    @AfterEach
    void tearDown() { server.stop(0); }

    private void single(Job j) {
        when(outbox.claim()).thenReturn(Optional.of(j), Optional.empty());
    }

    @Test @DisplayName("202 + валидный ack -> ACCEPTED с providerId")
    void accepted() {
        status = 202;
        body = "{\"status\":\"ACCEPTED\",\"notificationId\":\"" + id + "\",\"deliveryRequestId\":\"d-1\"}";
        Job j = job("user-1", 1);
        single(j);
        worker.dispatch();
        verify(outbox).finish(eq(j), eq("d-1"), isNull(), eq(0L));
    }

    @Test @DisplayName("202 но чужой notificationId -> INVALID_ACK")
    void invalidAck() {
        status = 202;
        body = "{\"status\":\"ACCEPTED\",\"notificationId\":\"" + UUID.randomUUID() + "\",\"deliveryRequestId\":\"d-1\"}";
        Job j = job("user-1", 1);
        single(j);
        worker.dispatch();
        verify(outbox).finish(eq(j), isNull(), eq("INVALID_ACK"), eq(0L));
    }

    @Test @DisplayName("503 + Retry-After -> ретрай с задержкой (А4)")
    void retry503() {
        status = 503; body = "{}"; retryAfter = "2";
        Job j = job("user-1", 1);
        single(j);
        worker.dispatch();
        verify(outbox).finish(eq(j), isNull(), eq("HTTP_503"), eq(2L));
    }

    @Test @DisplayName("400 -> терминальный FAILED")
    void terminal400() {
        status = 400; body = "{}";
        Job j = job("user-1", 1);
        single(j);
        worker.dispatch();
        verify(outbox).finish(eq(j), isNull(), eq("HTTP_400"), eq(0L));
    }

    @Test @DisplayName("Нет recipient -> NO_RECIPIENT без HTTP")
    void noRecipient() {
        Job j = job(null, 1);
        single(j);
        worker.dispatch();
        verify(outbox).finish(eq(j), isNull(), eq("NO_RECIPIENT"), eq(0L));
    }
}