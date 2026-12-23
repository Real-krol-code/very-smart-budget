package org.example.support;

import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import org.junit.jupiter.api.Tag;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

import java.util.UUID;

/**
 * База для интеграционных тестов: поднимает один временный PostgreSQL-контейнер
 * (образ совпадает с docker-compose.yml — postgres:16-alpine) и подставляет его
 * параметры подключения в Spring-контекст.
 *
 * <p>Тестовый контекст стартует с Flyway, поэтому схема БД создаётся миграциями,
 * а не вручную. Контейнер общий для всех интеграционных тестов JVM и удаляется
 * Testcontainers (Ryuk) после завершения прогона.</p>
 */
@Tag("integration")
@SpringBootTest
@ActiveProfiles("test")
@Epic("Инфраструктура тестирования")
@Feature("PostgreSQL Testcontainers")
public abstract class PostgresIntegrationTest {

    private static final DockerImageName POSTGRES_IMAGE =
            DockerImageName.parse("postgres:16-alpine");

    private static final PostgreSQLContainer POSTGRES =
            new PostgreSQLContainer(POSTGRES_IMAGE)
                    .withDatabaseName("smart_budget")
                    .withUsername("smart_budget")
                    .withPassword("integration_test_password");

    static {
        POSTGRES.start();
    }

    @DynamicPropertySource
    static void postgresProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    protected static String testcontainerJdbcUrl() {
        return POSTGRES.getJdbcUrl();
    }

    @Autowired
    protected JdbcTemplate jdbc;

    protected UUID insertUser(String email) {
        return jdbc.queryForObject("""
                        INSERT INTO users (email, password_hash, account_status)
                        VALUES (?, ?, 'ACTIVE')
                        RETURNING id
                        """,
                UUID.class,
                email,
                "$2a$04$integration.test.hash"
        );
    }

    protected UUID insertBankConnection(UUID userId, String externalUserId) {
        return jdbc.queryForObject("""
                        INSERT INTO bank_connections (
                            user_id,
                            provider_code,
                            external_account_id,
                            external_user_id,
                            connection_status
                        )
                        VALUES (?, 'SAME_BANK', ?, ?, 'ACTIVE')
                        RETURNING id
                        """,
                UUID.class,
                userId,
                "account-" + UUID.randomUUID(),
                externalUserId
        );
    }

    protected UUID insertExpenseCategory(String name) {
        return jdbc.queryForObject("""
                        INSERT INTO categories (name, category_type, is_system, is_active)
                        VALUES (?, 'EXPENSE', TRUE, TRUE)
                        RETURNING id
                        """,
                UUID.class,
                name
        );
    }
}
