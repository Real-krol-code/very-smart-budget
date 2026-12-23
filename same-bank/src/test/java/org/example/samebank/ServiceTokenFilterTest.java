package org.example.samebank;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ServiceTokenFilterTest {

    private final SameBankProps props = new SameBankProps(Map.of(
            "finance-backend", new SameBankProps.Client("tok-backend"),
            "demo-client", new SameBankProps.Client("tok-demo")));
    private final ServiceTokenFilter filter = new ServiceTokenFilter(props);

    private int status(String uri, String token) throws Exception {
        var req = new MockHttpServletRequest("GET", uri);
        if (token != null) req.addHeader("X-Service-Token", token);
        var res = new MockHttpServletResponse();
        filter.doFilter(req, res, new MockFilterChain());
        return res.getStatus();
    }

    @Test void ownClientPathPasses() throws Exception {
        assertEquals(200, status("/v1/clients/finance-backend/users/u/transactions", "tok-backend"));
    }

    @Test void demoClientOwnPathPasses() throws Exception {
        assertEquals(200, status("/v1/clients/demo-client/users/u/transactions", "tok-demo"));
    }

    @Test void foreignClientPathForbidden() throws Exception {
        assertEquals(403, status("/v1/clients/demo-client/users/u/transactions", "tok-backend"));
    }

    @Test void unknownTokenUnauthorized() throws Exception {
        assertEquals(401, status("/v1/clients/finance-backend/users/u/transactions", "bad"));
    }

    @Test void missingTokenUnauthorized() throws Exception {
        assertEquals(401, status("/v1/clients/finance-backend/users/u/transactions", null));
    }

    @Test void openPathsNeedNoToken() throws Exception {
        assertEquals(200, status("/actuator/health", null));
    }

    @Test void swaggerAndDocsPathsNeedNoToken() throws Exception {
        assertEquals(200, status("/swagger-ui/index.html", null));
        assertEquals(200, status("/v3/api-docs", null));
        assertEquals(200, status("/actuator/info", null));
    }

    @Test void authenticatedNonClientPathPasses() throws Exception {
        assertEquals(200, status("/v1/public", "tok-backend"));
    }
}
