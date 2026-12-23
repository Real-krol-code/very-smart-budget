ALTER TABLE transactions
    ADD COLUMN version BIGINT NOT NULL DEFAULT 0
        CHECK (version >= 0);

ALTER TABLE budgets
    ADD COLUMN version BIGINT NOT NULL DEFAULT 0
        CHECK (version >= 0);

CREATE FUNCTION category_snapshot(p_category_id UUID)
    RETURNS JSONB
    LANGUAGE sql
    STABLE
AS $$
SELECT CASE
           WHEN p_category_id IS NULL THEN NULL
           ELSE JSONB_BUILD_OBJECT(
                   'id', p_category_id,
                   'name', (
                       SELECT name
                       FROM categories
                       WHERE id = p_category_id
                   )
                )
           END;
$$;

ALTER TABLE transaction_category_history
DROP CONSTRAINT fk_category_history_transaction;

ALTER TABLE transaction_category_history
    ADD COLUMN previous_category_snapshot JSONB,
    ADD COLUMN new_category_snapshot JSONB,
    ADD COLUMN snapshots_reconstructed BOOLEAN NOT NULL DEFAULT FALSE;

UPDATE transaction_category_history
SET previous_category_snapshot = category_snapshot(previous_category_id),
    new_category_snapshot = category_snapshot(new_category_id),
    snapshots_reconstructed = TRUE;

CREATE FUNCTION assert_category_access(
    p_user_id UUID,
    p_category_id UUID
)
    RETURNS VOID
    LANGUAGE plpgsql
AS $$
BEGIN
    IF p_category_id IS NULL THEN
        RETURN;
END IF;

    PERFORM 1
    FROM categories
    WHERE id = p_category_id
      AND is_active
      AND (
          is_system
          OR user_id = p_user_id
      )
    FOR SHARE;

    IF NOT FOUND THEN
        RAISE EXCEPTION USING
            ERRCODE = 'P0422',
            MESSAGE = 'CATEGORY_UNAVAILABLE';
END IF;
END;
$$;

DO $$
BEGIN
    IF EXISTS (
        SELECT 1
        FROM transactions t
        JOIN categories c ON c.id = t.category_id
        WHERE NOT c.is_system
          AND c.user_id IS DISTINCT FROM t.user_id
    ) OR EXISTS (
        SELECT 1
        FROM transaction_classification_rules r
        JOIN categories c ON c.id = r.category_id
        WHERE NOT c.is_system
          AND c.user_id IS DISTINCT FROM r.user_id
    ) OR EXISTS (
        SELECT 1
        FROM budget_category_allocations a
        JOIN budgets b ON b.id = a.budget_id
        JOIN categories c ON c.id = a.category_id
        WHERE NOT c.is_system
          AND c.user_id IS DISTINCT FROM b.user_id
    ) THEN
        RAISE EXCEPTION
            'В существующих данных найдены ссылки на категории другого пользователя';
END IF;
END;
$$;

CREATE FUNCTION validate_category_reference()
    RETURNS TRIGGER
    LANGUAGE plpgsql
AS $$
DECLARE
v_user_id UUID;
BEGIN
    IF TG_ARGV[0] = 'allocation' THEN
SELECT user_id
INTO v_user_id
FROM budgets
WHERE id = NEW.budget_id
    FOR SHARE;

IF NOT FOUND THEN
            RAISE EXCEPTION USING
                ERRCODE = 'P0404',
                MESSAGE = 'BUDGET_NOT_FOUND';
END IF;
ELSE
        v_user_id := NEW.user_id;
END IF;

    PERFORM assert_category_access(v_user_id, NEW.category_id);

RETURN NEW;
END;
$$;

CREATE TRIGGER trg_transactions_category_access
    BEFORE INSERT OR UPDATE OF category_id, user_id
                     ON transactions
                         FOR EACH ROW
                         EXECUTE FUNCTION validate_category_reference('transaction');

CREATE TRIGGER trg_rules_category_access
    BEFORE INSERT OR UPDATE OF category_id, user_id
                     ON transaction_classification_rules
                         FOR EACH ROW
                         EXECUTE FUNCTION validate_category_reference('rule');

CREATE TRIGGER trg_allocations_category_access
    BEFORE INSERT OR UPDATE OF category_id, budget_id
                     ON budget_category_allocations
                         FOR EACH ROW
                         EXECUTE FUNCTION validate_category_reference('allocation');

CREATE FUNCTION prevent_owner_change()
    RETURNS TRIGGER
    LANGUAGE plpgsql
AS $$
BEGIN
    IF NEW.user_id IS DISTINCT FROM OLD.user_id THEN
        RAISE EXCEPTION USING
            ERRCODE = 'P0422',
            MESSAGE = 'OWNER_CHANGE_NOT_ALLOWED';
END IF;

RETURN NEW;
END;
$$;

CREATE TRIGGER trg_categories_owner_immutable
    BEFORE UPDATE OF user_id ON categories
    FOR EACH ROW
    EXECUTE FUNCTION prevent_owner_change();

CREATE TRIGGER trg_budgets_owner_immutable
    BEFORE UPDATE OF user_id ON budgets
    FOR EACH ROW
    EXECUTE FUNCTION prevent_owner_change();

CREATE TRIGGER trg_transactions_owner_immutable
    BEFORE UPDATE OF user_id ON transactions
    FOR EACH ROW
    EXECUTE FUNCTION prevent_owner_change();

CREATE FUNCTION change_transaction_category(
    p_user_id UUID,
    p_transaction_id UUID,
    p_category_id UUID,
    p_version BIGINT
)
    RETURNS transactions
    LANGUAGE plpgsql
AS $$
DECLARE
v_before transactions%ROWTYPE;
    v_after transactions%ROWTYPE;
    v_previous_snapshot JSONB;
    v_new_snapshot JSONB;
BEGIN
SELECT *
INTO STRICT v_before
FROM transactions
WHERE id = p_transaction_id
  AND user_id = p_user_id
    FOR UPDATE;

IF p_version IS NULL OR v_before.version <> p_version THEN
        RAISE EXCEPTION USING
            ERRCODE = 'P0409',
            MESSAGE = 'VERSION_CONFLICT';
END IF;

    IF v_before.category_id IS NOT DISTINCT FROM p_category_id THEN
        RETURN v_before;
END IF;

    PERFORM assert_category_access(p_user_id, p_category_id);

    v_previous_snapshot := category_snapshot(v_before.category_id);
    v_new_snapshot := category_snapshot(p_category_id);

UPDATE transactions
SET category_id = p_category_id,
    classification_method = 'MANUAL',
    classification_rule_id = NULL,
    version = version + 1,
    updated_at = CURRENT_TIMESTAMP
WHERE id = p_transaction_id
  AND user_id = p_user_id
  AND occurred_at = v_before.occurred_at
  AND version = p_version
    RETURNING * INTO v_after;

IF NOT FOUND THEN
        RAISE EXCEPTION USING
            ERRCODE = 'P0409',
            MESSAGE = 'VERSION_CONFLICT';
END IF;

INSERT INTO transaction_category_history (
    transaction_id,
    transaction_occurred_at,
    user_id,
    previous_category_id,
    new_category_id,
    changed_by_user_id,
    previous_category_snapshot,
    new_category_snapshot
)
VALUES (
           v_before.id,
           v_before.occurred_at,
           p_user_id,
           v_before.category_id,
           p_category_id,
           p_user_id,
           v_previous_snapshot,
           v_new_snapshot
       );

RETURN v_after;

EXCEPTION
    WHEN NO_DATA_FOUND THEN
        RAISE EXCEPTION USING
            ERRCODE = 'P0404',
            MESSAGE = 'TRANSACTION_NOT_FOUND';
END;
$$;