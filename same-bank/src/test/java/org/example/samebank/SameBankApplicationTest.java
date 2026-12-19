package org.example.samebank;

import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import io.qameta.allure.Story;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringApplication;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.Mockito.mockStatic;

@Epic("Same Bank API")
@Feature("Запуск приложения")
class SameBankApplicationTest {

    @Test
    @Story("Точка входа")
    @DisplayName("SameBankApplication.main делегирует SpringApplication.run")
    @Severity(SeverityLevel.NORMAL)
    void mainDelegatesToSpringApplication() {
        String[] args = {"--server.port=0"};

        try (var spring = mockStatic(SpringApplication.class)) {
            SameBankApplication.main(args);

            spring.verify(() -> SpringApplication.run(SameBankApplication.class, args));
        }
    }

    @Test
    @Story("Конфигурация приложения")
    @DisplayName("SameBankApplication создаётся как обычный класс")
    @Severity(SeverityLevel.NORMAL)
    void createsApplicationInstance() {
        assertNotNull(new SameBankApplication());
    }
}
