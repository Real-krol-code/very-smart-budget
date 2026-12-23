package org.example.notifier;

import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import io.qameta.allure.Story;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Epic("Same Notification Service")
@Feature("Push API")
class PushControllerTest {

    private final PushController controller = new PushController("test-token");

    private static PushController.PushRequest req(String recipient) {
        return new PushController.PushRequest(UUID.randomUUID(), recipient, "LIMIT_80", "text");
    }

    @Test
    @Story("Успешная доставка")
    @DisplayName("Верный Bearer -> 202 ACCEPTED с deliveryRequestId")
    @Severity(SeverityLevel.BLOCKER)
    void accepted() {
        var response = controller.push("Bearer test-token", "k1", req("user-1"));
        assertEquals(202, response.getStatusCode().value());
        var ack = (PushController.Ack) response.getBody();
        assertEquals("ACCEPTED", ack.status());
        assertNotNull(ack.deliveryRequestId());
    }

    @Test
    @Story("Аутентификация")
    @DisplayName("Неверный токен -> 401")
    @Severity(SeverityLevel.CRITICAL)
    void wrongToken() {
        assertEquals(401, controller.push("Bearer bad", "k", req("user-1")).getStatusCode().value());
    }

    @Test
    @Story("Сбой доставки")
    @DisplayName("recipient содержит fail -> 503 (сбой доставки)")
    @Severity(SeverityLevel.CRITICAL)
    void fail() {
        assertEquals(503, controller.push("Bearer test-token", "k", req("fail-user")).getStatusCode().value());
    }

    @Test
    @Story("Терминальная ошибка")
    @DisplayName("recipient содержит reject -> 400 (терминальный)")
    @Severity(SeverityLevel.NORMAL)
    void reject() {
        assertEquals(400, controller.push("Bearer test-token", "k", req("reject-user")).getStatusCode().value());
    }

    @Test
    @Story("Идемпотентность")
    @DisplayName("Повтор с тем же Idempotency-Key -> тот же deliveryRequestId")
    @Severity(SeverityLevel.CRITICAL)
    void idempotent() {
        var a = (PushController.Ack) controller.push("Bearer test-token", "same", req("user-2")).getBody();
        var b = (PushController.Ack) controller.push("Bearer test-token", "same", req("user-2")).getBody();
        assertEquals(a.deliveryRequestId(), b.deliveryRequestId());
    }

    @Test
    @Story("Граничные значения")
    @DisplayName("recipientId = null принимается как обычная доставка")
    @Severity(SeverityLevel.NORMAL)
    void nullRecipientIsAccepted() {
        var response = controller.push("Bearer test-token", "null-recipient", req(null));

        assertEquals(202, response.getStatusCode().value());
        var ack = (PushController.Ack) response.getBody();
        assertEquals("ACCEPTED", ack.status());
        assertNotNull(ack.deliveryRequestId());
    }

    @Test
    @Story("Идемпотентность")
    @DisplayName("Без Idempotency-Key каждая доставка получает свой deliveryRequestId")
    @Severity(SeverityLevel.NORMAL)
    void nullIdempotencyKeyGeneratesUniqueDeliveryId() {
        var first = (PushController.Ack) controller
                .push("Bearer test-token", null, req("user-4"))
                .getBody();
        var second = (PushController.Ack) controller
                .push("Bearer test-token", null, req("user-4"))
                .getBody();

        assertNotNull(first.deliveryRequestId());
        assertNotNull(second.deliveryRequestId());
        assertNotEquals(first.deliveryRequestId(), second.deliveryRequestId());
    }

    @Test
    @Story("Журнал доставок")
    @DisplayName("В /test/delivered только принятые")
    @Severity(SeverityLevel.NORMAL)
    void delivered() {
        controller.push("Bearer test-token", "k", req("user-3"));
        controller.push("Bearer test-token", "k", req("fail-user"));
        assertTrue(controller.delivered().stream().noneMatch(d -> d.recipientId().contains("fail")));
    }
}
