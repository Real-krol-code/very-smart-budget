package org.example.transaction.sync;

import org.example.integration.bank.BankDtos.BankTransactionDto;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.databind.json.JsonMapper;

import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@Repository
public class TransactionImportRepository {
    record BankIdentity(String source, String externalUserId) {
    }

    record Existing(UUID userId, boolean unchanged) {
    }

    private final JdbcClient jdbc;
    private final JsonMapper json;
    // C1: партиция месяца создаётся один раз на JVM, а не на каждую операцию
    private final Set<YearMonth> ensuredPartitions = ConcurrentHashMap.newKeySet();

    public TransactionImportRepository(JdbcClient jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    Optional<BankIdentity> lockConnection(UUID userId, UUID connectionId) {
        return jdbc.sql("""
                        SELECT provider_code, external_user_id
                        FROM bank_connections
                        WHERE id = :connection
                          AND user_id = :user
                          AND connection_status = 'ACTIVE'
                        FOR SHARE
                        """)
                .param("connection", connectionId)
                .param("user", userId)
                .query((rs, rowNum) -> new BankIdentity(
                        rs.getString("provider_code"),
                        rs.getString("external_user_id")
                ))
                .optional();
    }

    boolean reserve(UUID transactionId, UUID userId, BankIdentity identity, BankTransactionDto operation) {
        ensurePartitionOnce(operation);

        String payload = payload(operation);

        return jdbc.sql("""
                        INSERT INTO bank_operation_keys (
                            transaction_id,
                            user_id,
                            occurred_at,
                            source,
                            external_user_id,
                            external_transaction_id,
                            bank_payload
                        )
                        VALUES (
                            :id,
                            :user,
                            :occurredAt,
                            :source,
                            :externalUser,
                            :externalId,
                            CAST(:payload AS JSONB)
                        )
                        ON CONFLICT (
                            source,
                            external_user_id,
                            external_transaction_id
                        ) DO NOTHING
                        """)
                .param("id", transactionId)
                .param("user", userId)
                .param("occurredAt", operation.occurredAt())
                .param("source", identity.source())
                .param("externalUser", identity.externalUserId())
                .param("externalId", operation.id())
                .param("payload", payload)
                .update() == 1;
    }

    private void ensurePartitionOnce(BankTransactionDto operation) {
        YearMonth month = YearMonth.from(operation.occurredAt().atZoneSameInstant(ZoneOffset.UTC));
        if (ensuredPartitions.contains(month)) {
            return;
        }
        jdbc.sql("SELECT ensure_transaction_partition(:occurredAt)")
                .param("occurredAt", operation.occurredAt())
                .query((rs, rowNum) -> 1)
                .list();
        ensuredPartitions.add(month);
    }

    Existing findExisting(BankIdentity identity, BankTransactionDto operation) {
        return jdbc.sql("""
                            SELECT user_id,
                                   (
                                       occurred_at = :occurredAt
                                       AND (bank_payload - 'occurredAt') =
                                           (CAST(:payload AS JSONB) - 'occurredAt')
                                   ) AS unchanged
                            FROM bank_operation_keys
                            WHERE source = :source
                              AND external_user_id = :externalUser
                              AND external_transaction_id = :externalId
                            """)
                .param("occurredAt", operation.occurredAt())
                .param("payload", payload(operation))
                .param("source", identity.source())
                .param("externalUser", identity.externalUserId())
                .param("externalId", operation.id())
                .query((rs, rowNum) -> new Existing(
                        rs.getObject("user_id", UUID.class),
                        rs.getBoolean("unchanged")
                ))
                .single();
    }

    void insert(UUID userId, UUID connectionId, UUID transactionId, BankTransactionDto operation, long version) {
        jdbc.sql("""
                        INSERT INTO transactions (
                            id,
                            user_id,
                            bank_connection_id,
                            external_transaction_id,
                            bank_operation_id,
                            amount,
                            currency_code,
                            transaction_type,
                            merchant_name,
                            mcc,
                            description,
                            occurred_at,
                            transaction_source,
                            transaction_status,
                            version
                        )
                        VALUES (
                            :id,
                            :user,
                            :connection,
                            :externalId,
                            :id,
                            :amount,
                            :currency,
                            :type,
                            :merchant,
                            :mcc,
                            :description,
                            :occurredAt,
                            'BANK',
                            :status,
                            :version
                        )
                        """)
                .param("id", transactionId)
                .param("user", userId)
                .param("connection", connectionId)
                .param("externalId", operation.id())
                .param("amount", operation.amount())
                .param("currency", operation.currency())
                .param("type", operation.type())
                .param("merchant", operation.merchantName())
                .param("mcc", operation.mcc())
                .param("description", operation.description())
                .param("occurredAt", operation.occurredAt())
                .param("status", operation.status())
                .param("version", version)
                .update();
    }

    private String payload(BankTransactionDto operation) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("amount", operation.amount());
        values.put("currencyCode", operation.currency());
        values.put("transactionType", operation.type());
        values.put("merchantName", operation.merchantName());
        values.put("mcc", operation.mcc());
        values.put("description", operation.description());
        values.put("occurredAt", operation.occurredAt().toInstant().toString());
        values.put("transactionStatus", operation.status());
        return json.writeValueAsString(values);
    }
}