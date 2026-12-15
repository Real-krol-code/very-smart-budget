package org.example.samebank;

import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import io.qameta.allure.Story;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Epic("Same Bank API")
@Feature("OpenAPI-конфигурация")
class OpenApiConfigTest {

    @Test
    @Story("Security scheme")
    @DisplayName("sameBankOpenApi добавляет security scheme serviceToken")
    @Severity(SeverityLevel.NORMAL)
    void configuresServiceTokenSecurityScheme() {
        OpenAPI api = new OpenApiConfig().sameBankOpenApi();

        assertNotNull(api);
        assertNotNull(api.getComponents());
        SecurityScheme scheme = api.getComponents()
                .getSecuritySchemes()
                .get("serviceToken");
        assertNotNull(scheme);
        assertEquals(SecurityScheme.Type.APIKEY, scheme.getType());
        assertEquals(SecurityScheme.In.HEADER, scheme.getIn());
        assertEquals("X-Service-Token", scheme.getName());
        assertNotNull(api.getSecurity());
        assertEquals(1, api.getSecurity().size());
        assertTrue(api.getSecurity().getFirst().containsKey("serviceToken"));
    }
}
