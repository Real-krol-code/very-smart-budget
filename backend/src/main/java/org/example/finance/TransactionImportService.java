package org.example.finance;

import org.example.finance.BankDtos.BankTransactionDto;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

@Service
public class TransactionImportService {

    public enum Outcome {
        INSERTED,
        UNCHANGED,
        CHANGED_DUPLICATE
    }

    private record BankIdentity(String source, String externalUserId) {
    }

    private record Existing(UUID userId, boolean unchanged) {
    }

    private final JdbcClient jdbc;
    private final TransactionTemplate transaction;
    private final JsonMapper json = JsonMapper.builder().build();

    public TransactionImportService(
            JdbcClient jdbc,
            PlatformTransactionManager transactionManager
    ) {
        this.jdbc = jdbc;
        this.transaction = new TransactionTemplate(transactionManager);
        this.transaction.setPropagationBehavior(
                TransactionDefinition.PROPAGATION_REQUIRES_NEW
        );
    }

    public Outcome importOne(
            UUID userId,
            UUID connectionId,
            BankTransactionDto operation
    ) {
        return transaction.execute(status -> {
            BankIdentity identity = jdbc.sql("""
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
                    .optional()
                    .orElseThrow(() -> new ResponseStatusException(
                            HttpStatus.NOT_FOUND,
                            "active bank connection not found"
                    ));

            if (identity.externalUserId() == null
                    || identity.externalUserId().isBlank()) {
                throw new ResponseStatusException(
                        HttpStatus.UNPROCESSABLE_ENTITY,
                        "external_user_id is required for bank import"
                );
            }

            jdbc.sql("""
                            SELECT ensure_transaction_partition(:occurredAt)
                            """)
                    .param("occurredAt", operation.occurredAt())
                    .query((rs, rowNum) -> 1)
                    .list();

            UUID transactionId = UUID.randomUUID();
            String payload = payload(operation);

            int inserted = jdbc.sql("""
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
                    .update();

            if (inserted == 0) {
                Existing existing = jdbc.sql("""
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
                        .param("payload", payload)
                        .param("source", identity.source())
                        .param("externalUser", identity.externalUserId())
                        .param("externalId", operation.id())
                        .query((rs, rowNum) -> new Existing(
                                rs.getObject("user_id", UUID.class),
                                rs.getBoolean("unchanged")
                        ))
                        .single();

                if (!existing.userId().equals(userId)) {
                    throw new ResponseStatusException(
                            HttpStatus.CONFLICT,
                            "bank operation belongs to another user"
                    );
                }

                return existing.unchanged()
                        ? Outcome.UNCHANGED
                        : Outcome.CHANGED_DUPLICATE;
            }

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
                                transaction_status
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
                                :status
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
                    .update();

            return Outcome.INSERTED;
        });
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