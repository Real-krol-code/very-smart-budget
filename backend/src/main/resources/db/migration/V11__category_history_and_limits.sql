ALTER TABLE transactions ALTER COLUMN version SET DEFAULT 1;
UPDATE transactions SET version = 1 WHERE version = 0;

ALTER TABLE transaction_sync_runs
    ADD COLUMN classification_failed INTEGER NOT NULL DEFAULT 0
    CHECK (classification_failed >= 0 AND classification_failed <= records_inserted);

CREATE INDEX idx_history_by_transaction_time
    ON transaction_category_history (user_id, transaction_id, changed_at DESC, id DESC);

CREATE INDEX idx_dashboard_expenses
    ON transactions (user_id, occurred_at, category_id) INCLUDE (amount)
    WHERE transaction_type = 'EXPENSE' AND transaction_status = 'POSTED'
      AND currency_code = 'RUB';

CREATE TABLE notification_recipients (
    user_id UUID PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
    recipient_id VARCHAR(128) NOT NULL CHECK (btrim(recipient_id) <> '')
);

ALTER TABLE notification_outbox ADD COLUMN recipient_id VARCHAR(128);
