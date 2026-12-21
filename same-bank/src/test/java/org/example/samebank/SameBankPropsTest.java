package org.example.samebank;

import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import io.qameta.allure.Story;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

@Epic("Same Bank API")
@Feature("Конфигурация сервисных токенов")
class SameBankPropsTest {

    @Test
    @Story("Поиск клиента по токену")
    @DisplayName("Null-токен и отсутствующая конфигурация не проходят аутентификацию")
    @Severity(SeverityLevel.NORMAL)
    void nullTokenOrNullClientsReturnNull() {
        assertNull(new SameBankProps(null).clientForToken("token"));
        assertNull(new SameBankProps(Map.of("client", new SameBankProps.Client("token")))
                .clientForToken(null));
    }

    @Test
    @Story("Поиск клиента по токену")
    @DisplayName("Пустые клиенты и токены пропускаются, валидный клиент находится")
    @Severity(SeverityLevel.NORMAL)
    void skipsEmptyClientsAndTokens() {
        Map<String, SameBankProps.Client> clients = new LinkedHashMap<>();
        clients.put("without-client", null);
        clients.put("without-token", new SameBankProps.Client(null));
        clients.put("valid", new SameBankProps.Client("valid-token"));
        SameBankProps props = new SameBankProps(clients);

        assertEquals("valid", props.clientForToken("valid-token"));
        assertNull(props.clientForToken("unknown-token"));
    }
}
