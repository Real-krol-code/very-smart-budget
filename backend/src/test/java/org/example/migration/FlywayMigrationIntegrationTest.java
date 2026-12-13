package org.example.migration;

import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import io.qameta.allure.Story;
import org.example.support.PostgresIntegrationTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("integration")
@Epic("Инфраструктура данных")
@Feature("Flyway-миграции")
class FlywayMigrationIntegrationTest extends PostgresIntegrationTest {

    @Autowired
    private DataSource dataSource;

    @Test
    @Story("Изоляция тестовой базы")
    @DisplayName("Тестовый контекст подключается к PostgreSQL из Testcontainers, а не к локальной БД")
    @Severity(SeverityLevel.BLOCKER)
    void usesTestcontainerDatabase() throws SQLException {
        try (Connection connection = dataSource.getConnection()) {
            assertEquals(
                    testcontainerJdbcUrl(),
                    connection.getMetaData().getURL()
            );
        }
    }

    @Test
    @Story("Применение миграций при старте тестового контекста")
    @DisplayName("Все миграции применяются к временной PostgreSQL без ошибок")
    @Severity(SeverityLevel.BLOCKER)
    void appliesAllMigrationsWithoutFailures() {
        Integer failed = jdbc.queryForObject(
                "SELECT COUNT(*) FROM flyway_schema_history WHERE success = FALSE",
                Integer.class
        );
        Integer applied = jdbc.queryForObject(
                "SELECT COUNT(*) FROM flyway_schema_history WHERE success = TRUE",
                Integer.class
        );
        String latestVersion = jdbc.queryForObject("""
                        SELECT version
                        FROM flyway_schema_history
                        WHERE success = TRUE
                        ORDER BY installed_rank DESC
                        LIMIT 1
                        """,
                String.class
        );

        assertEquals(0, failed, "в истории Flyway не должно быть неуспешных миграций");
        assertTrue(applied >= 10, "ожидались все миграции V1..V10, применено: " + applied);
        assertEquals("10", latestVersion);
    }

    @Test
    @Story("Схема транзакций")
    @DisplayName("Схема содержит партиционированную таблицу transactions и функции обслуживания партиций")
    @Severity(SeverityLevel.CRITICAL)
    void createsPartitionedTransactionsTable() {
        String relkind = jdbc.queryForObject(
                "SELECT relkind FROM pg_class WHERE relname = 'transactions'",
                String.class
        );
        Integer functions = jdbc.queryForObject("""
                        SELECT COUNT(*)
                        FROM pg_proc
                        WHERE proname IN (
                            'ensure_transaction_partition',
                            'maintain_transaction_partitions'
                        )
                        """,
                Integer.class
        );
        Integer createdPartitions = jdbc.queryForObject(
                "SELECT public.maintain_transaction_partitions()",
                Integer.class
        );

        assertEquals("p", relkind, "transactions должна быть партиционированной таблицей");
        assertEquals(2, functions, "обе функции обслуживания партиций должны существовать");
        assertTrue(createdPartitions >= 0);
    }
}
