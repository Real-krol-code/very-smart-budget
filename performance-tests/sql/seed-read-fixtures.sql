-- =============================================================================
-- seed-read-fixtures.sql — детерминированный read-only набор для нагрузочных тестов
-- =============================================================================
-- Назначение: для уже существующего активного тестового пользователя создать
-- (идемпотентно) категории, бюджет, 24 операции, цель и уведомление за месяц.
--
-- Скрипт НЕ создаёт пользователя и НЕ хранит пароль. Пользователя создаёт
-- bootstrap backend (SPRING_PROFILES_ACTIVE=local + APP_BOOTSTRAP_ENABLED=true)
-- или provision-perf-users.sql. Запускать только на выделенной тестовой БД.
--
-- Параметры psql (обязательные):
--   :perf_email  — email существующего активного тестового пользователя
--   :perf_month  — месяц в формате YYYY-MM (например, текущий месяц backend)
--
-- Пример:
--   docker exec -i vsb-perf-db psql -U perf_user -d smart_budget_perf \
--     -v ON_ERROR_STOP=1 -v perf_email=perf-bootstrap@example.test \
--     -v perf_month=2026-12 -f - < performance-tests/sql/seed-read-fixtures.sql
--
-- Повторный запуск обновляет только fixture-операции с описанием
-- 'Gatling read-only fixture' и merchant_name LIKE 'Perf Merchant %' за
-- указанный месяц; остальные операции пользователя не изменяются.
-- Скрипт не предназначен для production.
-- =============================================================================

\set ON_ERROR_STOP on

SELECT set_config('perf.email', :'perf_email', false) AS _email,
       set_config('perf.month', :'perf_month', false) AS _month;

DO $$
DECLARE
    v_email       text := lower(btrim(current_setting('perf.email', true)));
    v_month_text  text := btrim(current_setting('perf.month', true));
    v_user_id     uuid;
    v_month       date;
    v_cat1        uuid;
    v_cat2        uuid;
    v_budget_id   uuid;
    v_goal_id     uuid;
    v_notif_id    uuid;
    v_ts          timestamptz;
    v_type        text;
    v_category    uuid;
    v_amount      numeric(19,4);
    i             integer;
BEGIN
    IF v_month_text IS NULL OR v_month_text !~ '^[0-9]{4}-(0[1-9]|1[0-2])$' THEN
        RAISE EXCEPTION 'perf_month must be YYYY-MM; got: %', v_month_text;
    END IF;
    v_month := make_date(substr(v_month_text, 1, 4)::int,
                         substr(v_month_text, 6, 2)::int, 1);

    SELECT u.id INTO v_user_id
      FROM users u
     WHERE lower(u.email) = v_email
       AND u.account_status = 'ACTIVE';
    IF v_user_id IS NULL THEN
        RAISE EXCEPTION
            'Active test user % was not found. Create it with the local bootstrap runner or provision-perf-users.sql first.',
            v_email;
    END IF;

    -- Two active EXPENSE categories owned by the test user.
    INSERT INTO categories (user_id, name, category_type, is_system, is_active)
    VALUES (v_user_id, 'Perf Groceries', 'EXPENSE', FALSE, TRUE)
    ON CONFLICT DO NOTHING;
    INSERT INTO categories (user_id, name, category_type, is_system, is_active)
    VALUES (v_user_id, 'Perf Transport', 'EXPENSE', FALSE, TRUE)
    ON CONFLICT DO NOTHING;

    SELECT c.id INTO v_cat1 FROM categories c
     WHERE c.user_id = v_user_id AND lower(c.name) = lower('Perf Groceries')
       AND c.category_type = 'EXPENSE';
    SELECT c.id INTO v_cat2 FROM categories c
     WHERE c.user_id = v_user_id AND lower(c.name) = lower('Perf Transport')
       AND c.category_type = 'EXPENSE';
    IF v_cat1 IS NULL OR v_cat2 IS NULL THEN
        RAISE EXCEPTION 'Could not resolve performance categories';
    END IF;
    UPDATE categories SET is_active = TRUE, updated_at = CURRENT_TIMESTAMP
     WHERE id IN (v_cat1, v_cat2) AND is_active = FALSE;

    -- Remove only our previous fixture transactions for this month, then insert 24.
    DELETE FROM transactions t
     WHERE t.user_id = v_user_id
       AND t.occurred_at >= (v_month::timestamp AT TIME ZONE 'UTC')
       AND t.occurred_at < ((v_month + INTERVAL '1 month')::timestamp AT TIME ZONE 'UTC')
       AND t.merchant_name LIKE 'Perf Merchant %'
       AND t.description = 'Gatling read-only fixture';

    -- The helper from V1 creates the monthly partition if it does not exist yet.
    PERFORM public.ensure_transaction_partition(((v_month + 3)::timestamp AT TIME ZONE 'UTC') + INTERVAL '12 hours');

    FOR i IN 1..24 LOOP
        v_ts := ((v_month + (i - 1))::timestamp AT TIME ZONE 'UTC') + INTERVAL '12 hours';
        IF i % 6 = 0 THEN
            v_type := 'INCOME';
            v_category := NULL;
            v_amount := 5000.00 + i;
        ELSE
            v_type := 'EXPENSE';
            v_category := CASE WHEN i % 2 = 0 THEN v_cat2 ELSE v_cat1 END;
            v_amount := 100.00 + i;
        END IF;
        -- external_transaction_id/bank_operation_id stay NULL: these are
        -- MANUAL operations, not bank imports. chk_transactions_bank_identity
        -- forbids an external id without the matching bank_operation_keys row.
        INSERT INTO transactions
            (user_id, category_id, amount, currency_code,
             transaction_type, merchant_name, mcc, description, occurred_at,
             transaction_source, classification_method, transaction_status, version)
        VALUES
            (v_user_id, v_category, v_amount, 'RUB',
             v_type, 'Perf Merchant ' || i, '5411', 'Gatling read-only fixture', v_ts,
             'MANUAL', CASE WHEN v_category IS NULL THEN 'NONE' ELSE 'MANUAL' END,
             'POSTED', 1);
    END LOOP;

    -- One budget for the month: 60% / 40% split of 100000.00 RUB.
    INSERT INTO budgets
        (id, user_id, period_start, period_end, planned_income, total_expense_limit,
         currency_code, budget_status, version)
    VALUES
        (gen_random_uuid(), v_user_id, v_month, (v_month + INTERVAL '1 month')::date,
         100000.00, 100000.00, 'RUB', 'ACTIVE', 1)
    ON CONFLICT (user_id, period_start) DO NOTHING;

    SELECT b.id INTO v_budget_id FROM budgets b
     WHERE b.user_id = v_user_id AND b.period_start = v_month;

    INSERT INTO budget_category_allocations
        (budget_id, category_id, allocation_amount, allocation_percentage)
    VALUES
        (v_budget_id, v_cat1, 60000.00, 60.00),
        (v_budget_id, v_cat2, 40000.00, 40.00)
    ON CONFLICT (budget_id, category_id) DO UPDATE
       SET allocation_amount = EXCLUDED.allocation_amount,
           allocation_percentage = EXCLUDED.allocation_percentage;

    -- One ACTIVE goal with 10000.00 already saved.
    INSERT INTO savings_goals
        (id, user_id, name, description, target_amount, currency_code, target_date,
         goal_status, saved_amount)
    SELECT gen_random_uuid(), v_user_id, 'Perf Savings Goal',
           'Read-only performance fixture', 100000.00, 'RUB',
           (CURRENT_DATE + 365), 'ACTIVE', 10000.00
     WHERE NOT EXISTS (
           SELECT 1 FROM savings_goals g
            WHERE g.user_id = v_user_id AND g.name = 'Perf Savings Goal'
     );
    SELECT g.id INTO v_goal_id FROM savings_goals g
     WHERE g.user_id = v_user_id AND g.name = 'Perf Savings Goal'
     ORDER BY g.created_at DESC LIMIT 1;

    -- Three notifications, so a page limit of 2 exercises real pagination.
    -- The trigger from V7 fills category_snapshot.
    INSERT INTO notifications
        (id, user_id, notification_type, title, message, category_id,
         period_month, threshold, spent_amount, limit_amount)
    VALUES
        (gen_random_uuid(), v_user_id, 'LIMIT_80', 'Лимит расходов',
         'Performance fixture: 80% threshold', v_cat1, v_month, 80,
         48000.00, 60000.00)
    ON CONFLICT (user_id, category_id, period_month, threshold) DO NOTHING;
    INSERT INTO notifications
        (id, user_id, notification_type, title, message, category_id,
         period_month, threshold, spent_amount, limit_amount)
    VALUES
        (gen_random_uuid(), v_user_id, 'LIMIT_100', 'Лимит расходов',
         'Performance fixture: 100% threshold', v_cat1, v_month, 100,
         60000.00, 60000.00)
    ON CONFLICT (user_id, category_id, period_month, threshold) DO NOTHING;
    INSERT INTO notifications
        (id, user_id, notification_type, title, message, category_id,
         period_month, threshold, spent_amount, limit_amount)
    VALUES
        (gen_random_uuid(), v_user_id, 'LIMIT_80', 'Лимит расходов',
         'Performance fixture: second category', v_cat2, v_month, 80,
         32000.00, 40000.00)
    ON CONFLICT (user_id, category_id, period_month, threshold) DO NOTHING;
    SELECT n.id INTO v_notif_id FROM notifications n
     WHERE n.user_id = v_user_id AND n.category_id = v_cat1
       AND n.period_month = v_month AND n.threshold = 80;

    RAISE NOTICE 'Read fixtures ready: email=%, month=%, category1=%, category2=%, budget=%, goal=%, notification=%',
        v_email, v_month_text, v_cat1, v_cat2, v_budget_id, v_goal_id, v_notif_id;
END;
$$;

\echo '== performance read fixtures seeded =='
