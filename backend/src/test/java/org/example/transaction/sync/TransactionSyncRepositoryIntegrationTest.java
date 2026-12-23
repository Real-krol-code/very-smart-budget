package org.example.transaction.sync;

import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import io.qameta.allure.Story;
import org.example.transaction.sync.TransactionSyncService.SyncType;
import org.example.support.PostgresIntegrationTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("integration")
@Epic("Банковские операции")
@Feature("Репозиторий синхронизации")
class TransactionSyncRepositoryIntegrationTest extends PostgresIntegrationTest {

    @Autowired
    private TransactionSyncRepository repository;

    @Test
    @Story("Активные подключения")
    @DisplayName("Выбираются только активные SAME_BANK подключения с external_user_id")
    @Severity(SeverityLevel.CRITICAL)
    void listsOnlyActiveSameBankConnectionsWithExternalUserId() {
        UUID userId = insertUser(uniqueEmail());
        UUID active = insertBankConnection(userId, "external-" + UUID.randomUUID());
        UUID withoutExternalUser = insertBankConnection(userId, null);
        UUID inactive = insertConnection(userId, "SAME_BANK", "ERROR", "external-" + UUID.randomUUID());
        UUID otherProvider = insertConnection(userId, "OTHER_BANK", "ACTIVE", "external-" + UUID.randomUUID());

        List<UUID> ids = repository.activeConnections().stream()
                .map(TransactionSyncRepository.ActiveConnection::id)
                .toList();

        assertTrue(ids.contains(active));
        assertFalse(ids.contains(withoutExternalUser));
        assertFalse(ids.contains(inactive));
        assertFalse(ids.contains(otherProvider));
        assertTrue(repository.activeConnectionIds().contains(active));
    }

    @Test
    @Story("Запуск синхронизации")
    @DisplayName("Повторный запуск для того же подключения и месяца не создаёт второй RUNNING-запуск")
    @Severity(SeverityLevel.CRITICAL)
    void rejectsDuplicateRunningSyncForSameConnectionAndMonth() {
        UUID userId = insertUser(uniqueEmail());
        UUID connectionId = insertBankConnection(userId, "external-" + UUID.randomUUID());
        YearMonth month = YearMonth.now(ZoneOffset.UTC);

        assertTrue(repository.start(
                UUID.randomUUID(), connectionId, userId, month, SyncType.MANUAL
        ));
        assertFalse(repository.start(
                UUID.randomUUID(), connectionId, userId, month, SyncType.MANUAL
        ));
    }

    private UUID insertConnection(
            UUID user,
            String provider,
            String status,
            String externalUserId
    ) {
        return jdbc.queryForObject("""
                        INSERT INTO bank_connections (
                            user_id, provider_code, external_account_id,
                            external_user_id, connection_status
                        )
                        VALUES (?, ?, ?, ?, ?)
                        RETURNING id
                        """,
                UUID.class,
                user,
                provider,
                "account-" + UUID.randomUUID(),
                externalUserId,
                status
        );
    }

    private static String uniqueEmail() {
        return "sync-repo-" + UUID.randomUUID() + "@example.com";
    }
}
