package org.example.samebank;

import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import io.qameta.allure.Story;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

@Epic("Same Bank API")
@Feature("Аутентификация сервиса")
class ServiceTokenFilterTest {
    private final ServiceTokenFilter filter =
            new ServiceTokenFilter(new SameBankProps("secret-token"));

    @Test
    @Story("Публичные endpoint")
    @DisplayName("Actuator и Swagger доступны без service token")
    @Severity(SeverityLevel.NORMAL)
    void actuatorAndDocsBypassTokenCheck() throws Exception {
        for (String uri : new String[]{"/actuator/health", "/swagger-ui/index.html", "/v3/api-docs"}) {
            var request = new MockHttpServletRequest("GET", uri);
            var response = new MockHttpServletResponse();
            var chain = new MockFilterChain();

            filter.doFilter(request, response, chain);

            assertEquals(200, response.getStatus());
            assertNotNull(chain.getRequest(), uri + " must reach the chain");
        }
    }

    @Test
    @Story("Защита API")
    @DisplayName("Запрос без X-Service-Token отклоняется 401")
    @Severity(SeverityLevel.BLOCKER)
    void missingTokenIsRejected() throws Exception {
        var request = new MockHttpServletRequest("GET", "/v1/users/ext-user-1/transactions");
        var response = new MockHttpServletResponse();
        var chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        assertEquals(401, response.getStatus());
        assertNull(chain.getRequest());
    }

    @Test
    @Story("Защита API")
    @DisplayName("Неверный X-Service-Token отклоняется 401")
    @Severity(SeverityLevel.BLOCKER)
    void wrongTokenIsRejected() throws Exception {
        var request = new MockHttpServletRequest("GET", "/v1/users/ext-user-1/transactions");
        request.addHeader("X-Service-Token", "wrong");
        var response = new MockHttpServletResponse();
        var chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        assertEquals(401, response.getStatus());
        assertNull(chain.getRequest());
    }

    @Test
    @Story("Защита API")
    @DisplayName("Верный токен пропускает запрос к API")
    @Severity(SeverityLevel.CRITICAL)
    void correctTokenReachesChain() throws Exception {
        var request = new MockHttpServletRequest("GET", "/v1/users/ext-user-1/transactions");
        request.addHeader("X-Service-Token", "secret-token");
        var response = new MockHttpServletResponse();
        var chain = new MockFilterChain();

        filter.doFilter(request, response, chain);

        assertEquals(200, response.getStatus());
        assertNotNull(chain.getRequest());
    }
}
