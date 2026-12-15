package org.example.notifier;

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

@Epic("Same Notification Service")
@Feature("Запуск приложения")
class NotifierApplicationTest {

    @Test
    @Story("Точка входа")
    @DisplayName("NotifierApplication.main делегирует SpringApplication.run")
    @Severity(SeverityLevel.NORMAL)
    void mainDelegatesToSpringApplication() {
        String[] args = {"--server.port=0"};

        try (var spring = mockStatic(SpringApplication.class)) {
            NotifierApplication.main(args);

            spring.verify(() -> SpringApplication.run(NotifierApplication.class, args));
        }
    }

    @Test
    @Story("Конфигурация приложения")
    @DisplayName("NotifierApplication создаётся как обычный класс")
    @Severity(SeverityLevel.NORMAL)
    void createsApplicationInstance() {
        assertNotNull(new NotifierApplication());
    }
}
