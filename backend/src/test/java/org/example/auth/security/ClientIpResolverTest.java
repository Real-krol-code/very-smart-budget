package org.example.auth.security;

import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import io.qameta.allure.Story;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Epic("Аутентификация")
@Feature("Определение IP клиента для rate limiting")
class ClientIpResolverTest {

    @Test
    @Story("Недоверенный заголовок")
    @DisplayName("Без настроенных доверенных proxy X-Forwarded-For полностью игнорируется")
    @Severity(SeverityLevel.CRITICAL)
    void ignoresForwardedHeaderWhenNoProxyIsTrusted() {
        ClientIpResolver resolver = new ClientIpResolver("");
        MockHttpServletRequest request = request("192.0.2.10", "203.0.113.7");

        assertEquals("192.0.2.10", resolver.resolve(request));
        assertEquals("192.0.2.10", new ClientIpResolver(null).resolve(request));
        assertEquals("192.0.2.10", new ClientIpResolver("  ").resolve(request));
    }

    @Test
    @Story("Доверенный proxy")
    @DisplayName("Первый недоверенный адрес справа становится ключом лимита")
    @Severity(SeverityLevel.CRITICAL)
    void usesRightmostUntrustedAddressFromTrustedProxy() {
        ClientIpResolver resolver = new ClientIpResolver("10.0.0.0/8");
        MockHttpServletRequest request = request(
                "10.0.0.1",
                "198.51.100.9, 203.0.113.7, 10.0.0.1"
        );

        assertEquals("203.0.113.7", resolver.resolve(request));
    }

    @Test
    @Story("Доверенный proxy")
    @DisplayName("Подделка левого элемента X-Forwarded-For не обходит лимит")
    @Severity(SeverityLevel.CRITICAL)
    void ignoresForgedLeftmostEntry() {
        ClientIpResolver resolver = new ClientIpResolver("10.0.0.0/8");
        MockHttpServletRequest request = request("10.0.0.1", "1.2.3.4, 203.0.113.7");

        assertEquals("203.0.113.7", resolver.resolve(request));
    }

    @Test
    @Story("Доверенный proxy")
    @DisplayName("Цепочка доверенных proxy пропускается справа налево")
    @Severity(SeverityLevel.NORMAL)
    void skipsChainOfTrustedProxies() {
        ClientIpResolver resolver = new ClientIpResolver("10.0.0.0/8, 172.16.0.0/12");
        MockHttpServletRequest request = request(
                "10.0.0.2",
                "198.51.100.9, 172.16.0.5, 10.0.0.1"
        );

        assertEquals("198.51.100.9", resolver.resolve(request));
    }

    @Test
    @Story("Доверенный proxy")
    @DisplayName("Если вся цепочка доверенная, используется адрес прямого пира")
    @Severity(SeverityLevel.NORMAL)
    void fallsBackToRemoteWhenWholeChainIsTrusted() {
        ClientIpResolver resolver = new ClientIpResolver("10.0.0.0/8");
        MockHttpServletRequest request = request("10.0.0.1", "10.0.0.2, 10.0.0.3");

        assertEquals("10.0.0.1", resolver.resolve(request));
    }

    @Test
    @Story("Доверенный proxy")
    @DisplayName("Пустой или отсутствующий X-Forwarded-For не ломает адрес пира")
    @Severity(SeverityLevel.NORMAL)
    void handlesMissingOrBlankForwardedHeader() {
        ClientIpResolver resolver = new ClientIpResolver("10.0.0.0/8");

        MockHttpServletRequest missing = new MockHttpServletRequest();
        missing.setRemoteAddr("10.0.0.1");
        assertEquals("10.0.0.1", resolver.resolve(missing));

        MockHttpServletRequest blank = request("10.0.0.1", "   ");
        assertEquals("10.0.0.1", resolver.resolve(blank));
    }

    @Test
    @Story("Доверенный proxy")
    @DisplayName("Некорректный элемент цепочки приводит к отказу от заголовка")
    @Severity(SeverityLevel.CRITICAL)
    void rejectsMalformedForwardedChain() {
        ClientIpResolver resolver = new ClientIpResolver("10.0.0.0/8");

        assertEquals(
                "10.0.0.1",
                resolver.resolve(request("10.0.0.1", "198.51.100.9, not-an-ip"))
        );
        assertEquals(
                "10.0.0.1",
                resolver.resolve(request("10.0.0.1", "198.51.100.9, 999.1.1.1"))
        );
    }

    @Test
    @Story("Доверенный proxy")
    @DisplayName("IPv6-адреса поддерживаются в доверенных сетях и заголовке")
    @Severity(SeverityLevel.NORMAL)
    void supportsIpv6Addresses() {
        ClientIpResolver resolver = new ClientIpResolver("2001:db8::/32");
        MockHttpServletRequest request = request("2001:db8::10", "198.51.100.9");

        assertEquals("198.51.100.9", resolver.resolve(request));
    }

    @Test
    @Story("Доверенный proxy")
    @DisplayName("Список доверенных сетей допускает пробелы и пустые элементы")
    @Severity(SeverityLevel.NORMAL)
    void parsesTrustedProxyListWithEmptyEntries() {
        ClientIpResolver resolver = new ClientIpResolver(" 10.0.0.0/8, , ");

        assertEquals(
                "203.0.113.7",
                resolver.resolve(request("10.0.0.1", "203.0.113.7"))
        );
    }

    @Test
    @Story("Доверенный proxy")
    @DisplayName("Некорректный CIDR в конфигурации отклоняется на старте")
    @Severity(SeverityLevel.NORMAL)
    void rejectsInvalidTrustedProxyConfiguration() {
        assertThrows(
                IllegalArgumentException.class,
                () -> new ClientIpResolver("10.0.0.0/99")
        );
    }

    @Test
    @Story("Проверка IP-литералов")
    @DisplayName("Только корректные IPv4/IPv6 литералы считаются адресами")
    @Severity(SeverityLevel.NORMAL)
    void recognizesOnlyIpLiterals() {
        assertTrue(ClientIpResolver.isIpLiteral("203.0.113.7"));
        assertTrue(ClientIpResolver.isIpLiteral("2001:db8::1"));
        assertFalse(ClientIpResolver.isIpLiteral(null));
        assertFalse(ClientIpResolver.isIpLiteral(""));
        assertFalse(ClientIpResolver.isIpLiteral("1.2.3"));
        assertFalse(ClientIpResolver.isIpLiteral("1.2.3.4.5"));
        assertFalse(ClientIpResolver.isIpLiteral("999.1.1.1"));
        assertFalse(ClientIpResolver.isIpLiteral("not-an-ip"));
        assertFalse(ClientIpResolver.isIpLiteral("1:2"));
        assertFalse(ClientIpResolver.isIpLiteral("2001:db8::zz"));
        assertFalse(ClientIpResolver.isIpLiteral("2001:db8::1::2"));
        assertFalse(ClientIpResolver.isIpLiteral("a".repeat(46)));
    }

    @Test
    @Story("Проверка IP-литералов")
    @DisplayName("Отсутствующий адрес пира не приводит к падению")
    @Severity(SeverityLevel.NORMAL)
    void handlesMissingRemoteAddress() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr(null);

        assertNull(new ClientIpResolver("10.0.0.0/8").resolve(request));
    }

    private static MockHttpServletRequest request(String remoteAddress, String forwardedFor) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr(remoteAddress);
        if (forwardedFor != null) {
            request.addHeader("X-Forwarded-For", forwardedFor);
        }
        return request;
    }
}
