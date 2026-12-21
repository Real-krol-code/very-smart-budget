package org.example.samebank;

import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import io.qameta.allure.Story;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.time.YearMonth;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Epic("Same Bank API")
@Feature("REST-контроллер и QA-инъекция сбоев")
class BankControllerTest {
    private final YearMonth month = YearMonth.now(ZoneOffset.UTC);
    private BankStore store;
    private BankController controller;

    @BeforeEach
    void setUp() {
        store = new BankStore();
        controller = new BankController(store);
    }

    @Test
    @Story("Выдача операций")
    @DisplayName("Известный пользователь получает страницу операций")
    @Severity(SeverityLevel.CRITICAL)
    void returnsPageForKnownUser() {
        var page = controller.transactions("client-1", "ext-user-1", month.toString(), null, 10);

        assertEquals(10, page.items().size());
        assertNotNull(page.nextCursor());
    }

    @Test
    @Story("Валидация запроса")
    @DisplayName("Отсутствующий или некорректный month и limit отклоняются")
    @Severity(SeverityLevel.CRITICAL)
    void rejectsMissingAndMalformedParameters() {
        assertEquals(400, status(() -> controller.transactions("client-1", "ext-user-1", null, null, 10)));
        assertEquals(400, status(() -> controller.transactions("client-1", "ext-user-1", " ", null, 10)));
        assertEquals(400, status(() -> controller.transactions("client-1", "ext-user-1", "2026-99", null, 10)));
        assertEquals(400, status(() -> controller.transactions("client-1", "ext-user-1", month.toString(), null, 0)));
        assertEquals(400, status(() -> controller.transactions("client-1", "ext-user-1", month.toString(), null, 201)));
    }

    @Test
    @Story("Валидация запроса")
    @DisplayName("Неизвестный пользователь и некорректный cursor отклоняются")
    @Severity(SeverityLevel.NORMAL)
    void unknownUserAndCursorAreRejected() {
        assertEquals(404, status(() -> controller.transactions("client-1", "unknown", month.toString(), null, 10)));
        assertEquals(400, status(() -> controller.transactions("client-1", "ext-user-1", month.toString(), "bad-cursor", 10)));
    }

    @Test
    @Story("Upsert операции")
    @DisplayName("Upsert сохраняет операцию для нового пользователя")
    @Severity(SeverityLevel.CRITICAL)
    void upsertStoresOperation() {
        controller.upsert("client-1", "ext-user-new", new BankModels.BankTransaction(
                "new-1", java.math.BigDecimal.TEN, "RUB", "EXPENSE", "Shop", "5411",
                "test", month.atDay(1).atTime(12, 0).atOffset(ZoneOffset.UTC), "POSTED"));

        var page = controller.transactions("client-1", "ext-user-new", month.toString(), null, 10);
        assertEquals(1, page.items().size());
        assertEquals("new-1", page.items().getFirst().id());
    }

    @Test
    @Story("Upsert операции")
    @DisplayName("Первый клиентский upsert сохраняет демо-операции и изолирован от другого клиента")
    @Severity(SeverityLevel.CRITICAL)
    void upsertPreservesSeededOperationsInClientNamespace() {
        controller.upsert("finance-backend", "ext-user-1", new BankModels.BankTransaction(
                "client-extra", java.math.BigDecimal.TEN, "RUB", "EXPENSE", "Shop", "5411",
                "client scoped", month.atDay(2).atTime(12, 0).atOffset(ZoneOffset.UTC), "POSTED"));

        var own = controller.transactions("finance-backend", "ext-user-1", month.toString(), null, 200);
        assertEquals(121, own.items().size());
        assertTrue(own.items().stream().anyMatch(t -> "client-extra".equals(t.id())));
        assertEquals(120, own.items().stream().filter(t -> t.id().startsWith("txn-")).count());

        var otherClient = controller.transactions("demo-client", "ext-user-1", month.toString(), null, 200);
        assertEquals(120, otherClient.items().size());
        assertTrue(otherClient.items().stream().noneMatch(t -> "client-extra".equals(t.id())));
    }

    @Test
    @Story("QA-инъекция сбоев")
    @DisplayName("HTTP 500 срабатывает один раз и затем снимается")
    @Severity(SeverityLevel.CRITICAL)
    void injectedHttp500IsConsumedOnce() {
        controller.setFault(new BankController.FaultRequest("HTTP_500", null, 1, "ext-user-1"));

        assertEquals(500, status(() -> controller.transactions("client-1", "ext-user-1", month.toString(), null, 10)));
        var page = controller.transactions("client-1", "ext-user-1", month.toString(), null, 10);
        assertEquals(10, page.items().size());
    }

    @Test
    @Story("QA-инъекция сбоев")
    @DisplayName("Счётчик сбоя уменьшается до полного исчерпания")
    @Severity(SeverityLevel.NORMAL)
    void faultCountIsDecrementedUntilExhausted() {
        controller.setFault(new BankController.FaultRequest("HTTP_500", null, 2, "ext-user-1"));

        assertEquals(500, status(() -> controller.transactions("client-1", "ext-user-1", month.toString(), null, 10)));
        assertEquals(500, status(() -> controller.transactions("client-1", "ext-user-1", month.toString(), null, 10)));
        assertEquals(10, controller.transactions("client-1", "ext-user-1", month.toString(), null, 10).items().size());
    }

    @Test
    @Story("QA-инъекция сбоев")
    @DisplayName("Сбой применяется только к указанному externalUserId")
    @Severity(SeverityLevel.CRITICAL)
    void faultIsScopedToExternalUser() {
        controller.setFault(new BankController.FaultRequest("HTTP_500", null, 1, "ext-user-empty"));

        assertEquals(10, controller.transactions("client-1", "ext-user-1", month.toString(), null, 10).items().size());
        assertEquals(500, status(() -> controller.transactions("client-1", "ext-user-empty", month.toString(), null, 10)));
        assertTrue(controller.transactions("client-1", "ext-user-empty", month.toString(), null, 10).items().isEmpty());
    }

    @Test
    @Story("QA-инъекция сбоев")
    @DisplayName("DELAY-сбой не меняет контракт ответа")
    @Severity(SeverityLevel.NORMAL)
    void delayFaultStillReturnsPage() {
        controller.setFault(new BankController.FaultRequest("DELAY", 1L, 1, null));

        var page = controller.transactions("client-1", "ext-user-1", month.toString(), null, 5);
        assertEquals(5, page.items().size());
    }

    @Test
    @Story("QA-инъекция сбоев")
    @DisplayName("Прерванный DELAY возвращает 503 и восстанавливает флаг прерывания")
    @Severity(SeverityLevel.NORMAL)
    void interruptedDelayFaultReturnsServiceUnavailable() {
        controller.setFault(new BankController.FaultRequest("DELAY", 10_000L, 1, "ext-user-1"));
        Thread.currentThread().interrupt();
        try {
            ResponseStatusException exception = assertThrows(
                    ResponseStatusException.class,
                    () -> controller.transactions("client-1", "ext-user-1", month.toString(), null, 10)
            );

            assertEquals(503, exception.getStatusCode().value());
            assertEquals("injected delay interrupted", exception.getReason());
            assertTrue(Thread.currentThread().isInterrupted());
        } finally {
            Thread.interrupted();
        }
    }

    @Test
    @Story("QA-инъекция сбоев")
    @DisplayName("Fault с неизвестным режимом не прерывает выдачу страницы")
    @Severity(SeverityLevel.NORMAL)
    void unknownFaultModeIsIgnored() {
        store.setFault("UNKNOWN", 0L, 1, "ext-user-1");

        var page = controller.transactions("client-1", "ext-user-1", month.toString(), null, 10);

        assertEquals(10, page.items().size());
    }

    @Test
    @Story("QA-инъекция сбоев")
    @DisplayName("FaultRequest с count=null использует один запуск")
    @Severity(SeverityLevel.NORMAL)
    void nullFaultCountDefaultsToOne() {
        controller.setFault(new BankController.FaultRequest("HTTP_500", null, null, "ext-user-1"));

        assertEquals(500, status(() -> controller.transactions("client-1", "ext-user-1", month.toString(), null, 10)));
        assertEquals(10, controller.transactions("client-1", "ext-user-1", month.toString(), null, 10).items().size());
    }

    @Test
    @Story("QA-инъекция сбоев")
    @DisplayName("Некорректный запрос установки сбоя отклоняется")
    @Severity(SeverityLevel.NORMAL)
    void invalidOrMissingFaultRequestIsRejected() {
        assertEquals(400, status(() -> controller.setFault(null)));
        assertEquals(400, status(() -> controller.setFault(
                new BankController.FaultRequest("BOOM", null, 1, null))));
        assertEquals(400, status(() -> controller.setFault(
                new BankController.FaultRequest(null, null, 1, null))));
    }

    @Test
    @Story("QA-инъекция сбоев")
    @DisplayName("Снятие сбоев восстанавливает нормальную работу")
    @Severity(SeverityLevel.CRITICAL)
    void clearFaultsRestoresNormalOperation() {
        controller.setFault(new BankController.FaultRequest("HTTP_500", null, 100, null));
        assertEquals(500, status(() -> controller.transactions("client-1", "ext-user-1", month.toString(), null, 10)));

        controller.clearFaults();
        assertEquals(10, controller.transactions("client-1", "ext-user-1", month.toString(), null, 10).items().size());
    }

    private static int status(org.junit.jupiter.api.function.Executable call) {
        var exception = assertThrows(ResponseStatusException.class, call);
        return exception.getStatusCode().value();
    }
}
