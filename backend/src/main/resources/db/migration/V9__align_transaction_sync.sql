ALTER TABLE users
DROP CONSTRAINT IF EXISTS chk_users_role;

ALTER TABLE users
DROP COLUMN IF EXISTS role;

CREATE TABLE IF NOT EXISTS transaction_sync_runs (
                                                     id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    bank_connection_id UUID NOT NULL,
    user_id UUID NOT NULL,
    period_month DATE NOT NULL,
    sync_type VARCHAR(20) NOT NULL DEFAULT 'SCHEDULED'
    CHECK (sync_type IN ('SCHEDULED', 'MANUAL')),
    sync_status VARCHAR(20) NOT NULL DEFAULT 'RUNNING'
    CHECK (
              sync_status IN (
              'RUNNING',
              'SUCCESS',
              'PARTIAL_SUCCESS',
              'FAILED'
                             )
    ),
    started_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    finished_at TIMESTAMPTZ,
    pages_fetched INTEGER NOT NULL DEFAULT 0,
    records_fetched INTEGER NOT NULL DEFAULT 0,
    records_inserted INTEGER NOT NULL DEFAULT 0,
    records_updated INTEGER NOT NULL DEFAULT 0,
    records_unchanged INTEGER NOT NULL DEFAULT 0,
    records_invalid INTEGER NOT NULL DEFAULT 0,
    records_failed INTEGER NOT NULL DEFAULT 0,
    last_cursor TEXT,
    error_details JSONB NOT NULL DEFAULT '[]'::JSONB,
    CONSTRAINT fk_sync_runs_connection
    FOREIGN KEY (bank_connection_id, user_id)
    REFERENCES bank_connections (id, user_id)
    ON DELETE CASCADE,
    CONSTRAINT chk_sync_runs_month_start
    CHECK (period_month = DATE_TRUNC('month', period_month)::DATE)
    );

CREATE UNIQUE INDEX IF NOT EXISTS uq_sync_runs_one_running
    ON transaction_sync_runs (bank_connection_id, period_month)
    WHERE sync_status = 'RUNNING';

CREATE INDEX IF NOT EXISTS idx_sync_runs_connection_month
    ON transaction_sync_runs (
    bank_connection_id,
    period_month,
    started_at DESC
    );

ALTER TABLE transaction_sync_runs
    ADD COLUMN IF NOT EXISTS records_changed_duplicates
    INTEGER NOT NULL DEFAULT 0
    CHECK (records_changed_duplicates >= 0);