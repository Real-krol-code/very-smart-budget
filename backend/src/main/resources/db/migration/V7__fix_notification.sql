DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM notifications) THEN
        RAISE EXCEPTION
            'Перед миграцией нужно восстановить категорию, месяц и порог существующих уведомлений';
END IF;
END;
$$;

ALTER TABLE notifications
    ADD COLUMN category_id UUID NOT NULL,
    ADD COLUMN category_snapshot JSONB NOT NULL,
    ADD COLUMN period_month DATE NOT NULL,
    ADD COLUMN threshold SMALLINT NOT NULL,
    ADD COLUMN spent_amount NUMERIC(19, 4) NOT NULL,
    ADD COLUMN limit_amount NUMERIC(19, 4) NOT NULL;

ALTER TABLE notifications
    ADD CONSTRAINT chk_notifications_month
        CHECK (EXTRACT(DAY FROM period_month) = 1),
    ADD CONSTRAINT chk_notifications_threshold
        CHECK (threshold IN (80, 100)),
    ADD CONSTRAINT chk_notifications_spent
        CHECK (spent_amount >= 0),
    ADD CONSTRAINT chk_notifications_limit
        CHECK (limit_amount > 0),
    ADD CONSTRAINT uq_notifications_threshold
        UNIQUE (user_id, category_id, period_month, threshold);

CREATE FUNCTION fill_notification_category_snapshot()
    RETURNS TRIGGER
    LANGUAGE plpgsql
AS $$
BEGIN
    PERFORM assert_category_access(NEW.user_id, NEW.category_id);

    NEW.category_snapshot := category_snapshot(NEW.category_id);

RETURN NEW;
END;
$$;

CREATE TRIGGER trg_notifications_category_snapshot
    BEFORE INSERT ON notifications
    FOR EACH ROW
    EXECUTE FUNCTION fill_notification_category_snapshot();