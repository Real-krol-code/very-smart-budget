CREATE TABLE idempotency_records (
                                     user_id         UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
                                     operation       VARCHAR(100) NOT NULL CHECK (BTRIM(operation) <> ''),
                                     resource_id     VARCHAR(255) NOT NULL CHECK (BTRIM(resource_id) <> ''),
                                     idempotency_key  VARCHAR(200) NOT NULL CHECK (BTRIM(idempotency_key) <> ''),
                                     request_hash    VARCHAR(64) NOT NULL CHECK (request_hash ~ '^[0-9a-f]{64}$'),
    response_status SMALLINT NOT NULL CHECK (response_status BETWEEN 200 AND 299),
    response_body   JSONB NOT NULL,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    expires_at      TIMESTAMPTZ NOT NULL,

    PRIMARY KEY (
        user_id,
        operation,
        resource_id,
        idempotency_key
    ),

    CHECK (expires_at > created_at)
);

CREATE INDEX idx_idempotency_records_expiration
    ON idempotency_records (expires_at);

CREATE TABLE import_runs (
                             id                    UUID PRIMARY KEY DEFAULT gen_random_uuid(),
                             user_id               UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
                             source                VARCHAR(100) NOT NULL CHECK (BTRIM(source) <> ''),
                             external_user_id      VARCHAR(255) NOT NULL CHECK (BTRIM(external_user_id) <> ''),
                             period_month          DATE NOT NULL CHECK (EXTRACT(DAY FROM period_month) = 1),
                             status                VARCHAR(20) NOT NULL DEFAULT 'RUNNING'
                                 CHECK (status IN ('RUNNING', 'COMPLETE', 'PARTIAL', 'FAILED')),
                             received              BIGINT NOT NULL DEFAULT 0 CHECK (received >= 0),
                             added                 BIGINT NOT NULL DEFAULT 0 CHECK (added >= 0),
                             skipped               BIGINT NOT NULL DEFAULT 0 CHECK (skipped >= 0),
                             rejected              BIGINT NOT NULL DEFAULT 0 CHECK (rejected >= 0),
                             unprocessed           BIGINT NOT NULL DEFAULT 0 CHECK (unprocessed >= 0),
                             changed_duplicates    BIGINT NOT NULL DEFAULT 0 CHECK (changed_duplicates >= 0),
                             classification_failed BIGINT NOT NULL DEFAULT 0 CHECK (classification_failed >= 0),
                             errors                JSONB NOT NULL DEFAULT '[]'::JSONB,
                             started_at            TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
                             finished_at           TIMESTAMPTZ,

                             CHECK (JSONB_TYPEOF(errors) = 'array'),
                             CHECK (changed_duplicates <= skipped),
                             CHECK (classification_failed <= added),

                             CHECK (
                                 (status = 'RUNNING' AND finished_at IS NULL)
                                     OR
                                 (
                                     status <> 'RUNNING'
                                         AND finished_at IS NOT NULL
                                         AND received = added + skipped + rejected + unprocessed
                                     )
                                 ),

                             CHECK (status <> 'COMPLETE' OR unprocessed = 0)
);

CREATE INDEX idx_import_runs_user_started
    ON import_runs (user_id, started_at DESC, id DESC);