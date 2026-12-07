ALTER TABLE budgets
ALTER COLUMN planned_income TYPE NUMERIC(23, 4),
    ALTER COLUMN total_expense_limit TYPE NUMERIC(23, 4),
    ALTER COLUMN version SET DEFAULT 1;

ALTER TABLE budget_category_allocations
ALTER COLUMN allocation_amount TYPE NUMERIC(23, 4);

ALTER TABLE notifications
ALTER COLUMN spent_amount TYPE NUMERIC(23, 4),
    ALTER COLUMN limit_amount TYPE NUMERIC(23, 4);

UPDATE budgets
SET version = 1
WHERE version = 0;

ALTER TABLE budgets
    ADD CONSTRAINT chk_budgets_calendar_month
        CHECK (
            EXTRACT(DAY FROM period_start) = 1
                AND period_end = (period_start + INTERVAL '1 month')::DATE
    );

CREATE TABLE notification_outbox (
                                     notification_id UUID PRIMARY KEY
                                         REFERENCES notifications(id) ON DELETE CASCADE,
                                     delivery_status VARCHAR(20) NOT NULL DEFAULT 'PENDING'
                                         CHECK (delivery_status IN ('PENDING', 'ACCEPTED', 'FAILED')),
                                     attempt_count INTEGER NOT NULL DEFAULT 0
                                         CHECK (attempt_count >= 0),
                                     next_attempt_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
                                     provider_request_id TEXT,
                                     last_error TEXT,
                                     created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
                                     updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_notification_outbox_pending
    ON notification_outbox (next_attempt_at, notification_id)
    WHERE delivery_status = 'PENDING';