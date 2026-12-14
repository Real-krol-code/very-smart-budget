package org.example.notifier;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PushControllerTest {

    private final PushController controller = new PushController("test-token");

    private static PushController.PushRequest req(String recipient) {
        return new PushController.PushRequest(UUID.randomUUID(), recipient, "LIMIT_80", "text");
    }

    @Test @DisplayName("Верный Bearer -> 202 ACCEPTED с deliveryRequestId")
    void accepted() {
        var response = controller.push("Bearer test-token", "k1", req("user-1"));
        assertEquals(202, response.getStatusCode().value());
        var ack = (PushController.Ack) response.getBody();
        assertEquals("ACCEPTED", ack.status());
        assertNotNull(ack.deliveryRequestId());
    }

    @Test @DisplayName("Неверный токен -> 401")
    void wrongToken() {
        assertEquals(401, controller.push("Bearer bad", "k", req("user-1")).getStatusCode().value());
    }

    @Test @DisplayName("recipient содержит fail -> 503 (сбой доставки)")
    void fail() {
        assertEquals(503, controller.push("Bearer test-token", "k", req("fail-user")).getStatusCode().value());
    }

    @Test @DisplayName("recipient содержит reject -> 400 (терминальный)")
    void reject() {
        assertEquals(400, controller.push("Bearer test-token", "k", req("reject-user")).getStatusCode().value());
    }

    @Test @DisplayName("Повтор с тем же Idempotency-Key -> тот же deliveryRequestId")
    void idempotent() {
        var a = (PushController.Ack) controller.push("Bearer test-token", "same", req("user-2")).getBody();
        var b = (PushController.Ack) controller.push("Bearer test-token", "same", req("user-2")).getBody();
        assertEquals(a.deliveryRequestId(), b.deliveryRequestId());
    }

    @Test @DisplayName("В /test/delivered только принятые")
    void delivered() {
        controller.push("Bearer test-token", "k", req("user-3"));
        controller.push("Bearer test-token", "k", req("fail-user"));
        assertTrue(controller.delivered().stream().noneMatch(d -> d.recipientId().contains("fail")));
    }
}
