ALTER TABLE users ADD COLUMN IF NOT EXISTS role VARCHAR(20) NOT NULL DEFAULT 'USER';
ALTER TABLE users DROP CONSTRAINT IF EXISTS chk_users_role;
ALTER TABLE users ADD CONSTRAINT chk_users_role CHECK (role IN ('USER', 'ADMIN'));

ALTER TABLE bank_connections ADD COLUMN IF NOT EXISTS external_user_id VARCHAR(255);
ALTER TABLE bank_connections DROP CONSTRAINT IF EXISTS chk_bank_connections_external_user;
ALTER TABLE bank_connections ADD CONSTRAINT chk_bank_connections_external_user
    CHECK (external_user_id IS NULL OR BTRIM(external_user_id) <> '');

CREATE TABLE IF NOT EXISTS transaction_sync_runs (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    bank_connection_id  UUID NOT NULL,
    user_id             UUID NOT NULL,
    period_month        DATE NOT NULL,
    sync_type           VARCHAR(20) NOT NULL DEFAULT 'SCHEDULED'
                        CHECK (sync_type IN ('SCHEDULED', 'MANUAL')),
    sync_status         VARCHAR(20) NOT NULL DEFAULT 'RUNNING'
                        CHECK (sync_status IN ('RUNNING', 'SUCCESS', 'PARTIAL_SUCCESS', 'FAILED')),
    started_at          TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    finished_at         TIMESTAMPTZ,
    pages_fetched       INTEGER NOT NULL DEFAULT 0,
    records_fetched     INTEGER NOT NULL DEFAULT 0,
    records_inserted    INTEGER NOT NULL DEFAULT 0,
    records_updated     INTEGER NOT NULL DEFAULT 0,
    records_unchanged   INTEGER NOT NULL DEFAULT 0,
    records_invalid     INTEGER NOT NULL DEFAULT 0,
    records_failed      INTEGER NOT NULL DEFAULT 0,
    last_cursor         TEXT,
    error_details       JSONB NOT NULL DEFAULT '[]'::JSONB,
    CONSTRAINT fk_sync_runs_connection
        FOREIGN KEY (bank_connection_id, user_id)
        REFERENCES bank_connections (id, user_id) ON DELETE CASCADE,
    CONSTRAINT chk_sync_runs_month_start
        CHECK (period_month = DATE_TRUNC('month', period_month)::DATE)
);

CREATE UNIQUE INDEX IF NOT EXISTS uq_sync_runs_one_running
    ON transaction_sync_runs (bank_connection_id, period_month)
    WHERE sync_status = 'RUNNING';

CREATE INDEX IF NOT EXISTS idx_sync_runs_connection_month
    ON transaction_sync_runs (bank_connection_id, period_month, started_at DESC);

CREATE TABLE IF NOT EXISTS transaction_external_keys (
    bank_connection_id      UUID NOT NULL,
    external_transaction_id VARCHAR(255) NOT NULL,
    user_id                 UUID NOT NULL,
    transaction_id          UUID NOT NULL,
    transaction_occurred_at TIMESTAMPTZ NOT NULL,
    created_at              TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_transaction_external_keys
        PRIMARY KEY (bank_connection_id, external_transaction_id),
    CONSTRAINT fk_external_keys_connection
        FOREIGN KEY (bank_connection_id, user_id)
        REFERENCES bank_connections (id, user_id) ON DELETE CASCADE,
    CONSTRAINT fk_external_keys_transaction
        FOREIGN KEY (transaction_id, user_id, transaction_occurred_at)
        REFERENCES transactions (id, user_id, occurred_at)
        ON UPDATE CASCADE ON DELETE CASCADE
        DEFERRABLE INITIALLY DEFERRED
);

CREATE INDEX IF NOT EXISTS idx_external_keys_transaction
    ON transaction_external_keys (transaction_id, transaction_occurred_at);

ALTER TABLE savings_goal_contributions
    DROP CONSTRAINT IF EXISTS fk_contributions_transaction;
ALTER TABLE savings_goal_contributions
    ADD CONSTRAINT fk_contributions_transaction
        FOREIGN KEY (transaction_id, user_id, transaction_occurred_at)
        REFERENCES transactions (id, user_id, occurred_at)
        ON UPDATE CASCADE ON DELETE SET NULL (transaction_id, transaction_occurred_at);

ALTER TABLE notifications
    DROP CONSTRAINT IF EXISTS fk_notifications_transaction;
ALTER TABLE notifications
    ADD CONSTRAINT fk_notifications_transaction
        FOREIGN KEY (related_transaction_id, user_id, related_transaction_at)
        REFERENCES transactions (id, user_id, occurred_at)
        ON UPDATE CASCADE ON DELETE SET NULL (related_transaction_id, related_transaction_at);
