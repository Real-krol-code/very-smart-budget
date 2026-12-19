package org.example;

import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import io.qameta.allure.Story;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringApplication;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.Mockito.mockStatic;

@Epic("Приложение")
@Feature("Точки входа")
class ApplicationEntryPointTest {

    @Test
    @Story("Точки входа")
    @DisplayName("Main печатает приветствие и создаётся как обычный класс")
    @Severity(SeverityLevel.CRITICAL)
    void mainPrintsGreeting() {
        assertNotNull(new Main());
        PrintStream original = System.out;
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        System.setOut(new PrintStream(output, true, StandardCharsets.UTF_8));
        try {
            Main.main(new String[0]);
        } finally {
            System.setOut(original);
        }

        assertEquals("Hello, World!", output.toString(StandardCharsets.UTF_8).trim());
    }

    @Test
    @Story("Точки входа")
    @DisplayName("FinanceApplication.main делегирует запуск SpringApplication.run")
    @Severity(SeverityLevel.CRITICAL)
    void financeApplicationMainDelegatesToSpringApplication() {
        String[] args = {"--spring.main.banner-mode=off"};

        try (var spring = mockStatic(SpringApplication.class)) {
            FinanceApplication.main(args);

            spring.verify(() -> SpringApplication.run(FinanceApplication.class, args));
        }
    }
}
