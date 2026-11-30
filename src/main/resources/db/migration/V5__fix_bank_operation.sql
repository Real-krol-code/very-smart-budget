DO $$
BEGIN
    IF EXISTS (
        SELECT 1
        FROM transactions t
        LEFT JOIN bank_connections bc
            ON bc.id = t.bank_connection_id
           AND bc.user_id = t.user_id
        WHERE t.external_transaction_id IS NOT NULL
          AND (
              bc.id IS NULL
              OR bc.external_user_id IS NULL
              OR BTRIM(bc.external_user_id) = ''
          )
    ) THEN
        RAISE EXCEPTION
            'Для существующих банковских операций нужно заполнить external_user_id';
END IF;

    IF EXISTS (
        SELECT 1
        FROM transactions
        WHERE transaction_source = 'BANK'
          AND external_transaction_id IS NULL
    ) THEN
        RAISE EXCEPTION
            'У существующей банковской операции отсутствует внешний ID';
END IF;
END;
$$;

CREATE TABLE bank_operation_keys (
                                     transaction_id          UUID PRIMARY KEY,
                                     user_id                 UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
                                     occurred_at             TIMESTAMPTZ NOT NULL,
                                     source                  VARCHAR(100) NOT NULL CHECK (BTRIM(source) <> ''),
                                     external_user_id        VARCHAR(255) NOT NULL CHECK (BTRIM(external_user_id) <> ''),
                                     external_transaction_id VARCHAR(255) NOT NULL CHECK (BTRIM(external_transaction_id) <> ''),
                                     bank_payload            JSONB NOT NULL,
                                     created_at              TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

                                     CONSTRAINT uq_bank_operation_external
                                         UNIQUE (source, external_user_id, external_transaction_id),

                                     CONSTRAINT uq_bank_operation_reference
                                         UNIQUE (
                                                 transaction_id,
                                                 user_id,
                                                 occurred_at,
                                                 external_transaction_id
                                             )
);

INSERT INTO bank_operation_keys (
    transaction_id,
    user_id,
    occurred_at,
    source,
    external_user_id,
    external_transaction_id,
    bank_payload
)
SELECT
    t.id,
    t.user_id,
    t.occurred_at,
    bc.provider_code,
    bc.external_user_id,
    t.external_transaction_id,
    JSONB_BUILD_OBJECT(
            'amount', t.amount,
            'currencyCode', t.currency_code,
            'transactionType', t.transaction_type,
            'merchantName', t.merchant_name,
            'mcc', t.mcc,
            'description', t.description,
            'occurredAt', t.occurred_at,
            'transactionStatus', t.transaction_status
    )
FROM transactions t
         JOIN bank_connections bc
              ON bc.id = t.bank_connection_id
                  AND bc.user_id = t.user_id
WHERE t.external_transaction_id IS NOT NULL;

ALTER TABLE transactions
    ADD COLUMN bank_operation_id UUID;

UPDATE transactions
SET bank_operation_id = id
WHERE external_transaction_id IS NOT NULL;

ALTER TABLE transactions
    ADD CONSTRAINT chk_transactions_bank_identity
        CHECK (
            (
                external_transaction_id IS NULL
                    AND bank_operation_id IS NULL
                    AND transaction_source <> 'BANK'
                )
                OR
            (
                external_transaction_id IS NOT NULL
                    AND bank_operation_id IS NOT NULL
                    AND bank_operation_id = id
                )
            );

ALTER TABLE transactions
    ADD CONSTRAINT fk_transactions_bank_operation
        FOREIGN KEY (
                     bank_operation_id,
                     user_id,
                     occurred_at,
                     external_transaction_id
            )
            REFERENCES bank_operation_keys (
                                            transaction_id,
                                            user_id,
                                            occurred_at,
                                            external_transaction_id
                );

DROP INDEX uq_transactions_external_id_timestamp;

CREATE FUNCTION prevent_bank_operation_key_update()
    RETURNS TRIGGER
    LANGUAGE plpgsql
AS $$
BEGIN
    RAISE EXCEPTION USING
        ERRCODE = 'P0422',
        MESSAGE = 'BANK_OPERATION_IDENTITY_IMMUTABLE';
END;
$$;

CREATE TRIGGER trg_bank_operation_key_immutable
    BEFORE UPDATE ON bank_operation_keys
    FOR EACH ROW
    EXECUTE FUNCTION prevent_bank_operation_key_update();