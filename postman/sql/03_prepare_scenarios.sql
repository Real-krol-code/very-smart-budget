-- =============================================================================
-- 03_prepare_scenarios.sql — изолированные данные для коллекций 17–23
-- =============================================================================
-- Назначение: подготовить воспроизводимые предусловия для новых системных
-- коллекций, которые проверяют дашборд, уведомления, лимиты бюджета,
-- автоклассификацию и историю категорий.
--
-- Идея изоляции: сценарии используют выделенные месяцы 2030-01…2030-07.
-- В них нет демо-операций Same Bank (те создаются на текущий месяц), поэтому
-- числовые ожидания в Postman детерминированы. Перед каждым прогоном данные
-- этих месяцев для QA-пользователя удаляются и создаются заново.
--
-- Скрипт идемпотентен, не меняет схему БД и не трогает данные других
-- пользователей, кроме собственного QA-пользователя и его "соседа"
-- qa-other@example.com (нужен для проверок изоляции доступа).
--
-- Запуск вручную:
--   docker compose exec -T postgres psql -U smart_budget -d smart_budget \
--     -v ON_ERROR_STOP=1 -v qa_email=admin@example.com \
--     -f - < postman/sql/03_prepare_scenarios.sql
--
-- Параметры psql:
--   :qa_email — email пользователя, под которым логинится Postman.
-- =============================================================================

\set ON_ERROR_STOP on

\echo '== QA scenarios: prepare start =='

SELECT set_config('qa.email', :'qa_email', false) AS _email;

DO $$
DECLARE
    v_email       text := btrim(current_setting('qa.email', true));
    v_user        uuid;
    v_other       uuid;
    v_groceries   uuid;
    v_transport   uuid;
    v_archived    uuid;
    v_budget      uuid;
    v_count       integer;
BEGIN
    IF v_email IS NULL OR v_email = '' THEN
        RAISE EXCEPTION 'Не задан :qa_email (psql -v qa_email=<email>)';
    END IF;

    SELECT u.id INTO v_user
      FROM users u
     WHERE lower(u.email) = lower(v_email)
       AND u.account_status = 'ACTIVE';

    IF v_user IS NULL THEN
        RAISE EXCEPTION 'QA-пользователь % не найден или не ACTIVE', v_email;
    END IF;

    ---------------------------------------------------------------------------
    -- 1. Второй пользователь для проверок изоляции доступа
    ---------------------------------------------------------------------------
    -- Пароль совпадает с QA-пользователем: копируется тот же BCrypt-хэш.
    INSERT INTO users (email, password_hash, account_status)
    SELECT 'qa-other@example.com', u.password_hash, 'ACTIVE'
      FROM users u
     WHERE u.id = v_user
    ON CONFLICT (LOWER(email)) DO UPDATE
        SET password_hash = EXCLUDED.password_hash,
            account_status = 'ACTIVE',
            updated_at = CURRENT_TIMESTAMP;

    SELECT u.id INTO v_other
      FROM users u
     WHERE lower(u.email) = 'qa-other@example.com';

    ---------------------------------------------------------------------------
    -- 2. Категории QA-пользователя
    ---------------------------------------------------------------------------
    SELECT c.id INTO v_groceries
      FROM categories c
     WHERE c.user_id = v_user
       AND c.category_type = 'EXPENSE'
       AND lower(c.name) = lower('QA Groceries');

    SELECT c.id INTO v_transport
      FROM categories c
     WHERE c.user_id = v_user
       AND c.category_type = 'EXPENSE'
       AND lower(c.name) = lower('QA Transport');

    IF v_groceries IS NULL OR v_transport IS NULL THEN
        RAISE EXCEPTION 'Не найдены категории QA Groceries / QA Transport. Сначала выполните 00_prepare_dataset.sql';
    END IF;

    ---------------------------------------------------------------------------
    -- 3. Очистка выделенных месяцев 2030-01…2030-07
    ---------------------------------------------------------------------------
    -- Порядок важен: сначала транзакции (каскадно чистит историю категорий),
    -- затем ключи банковских операций, уведомления (каскадно outbox),
    -- бюджеты (каскадно allocations), запуски синхронизации.
    --
    -- Удаляются только операции с внешними id qa-*: ключи «чужих» операций
    -- остаются, поэтому повторная синхронизация не импортирует их заново.
    DELETE FROM transactions
     WHERE user_id = v_user
       AND occurred_at >= TIMESTAMPTZ '2030-01-01 00:00:00+00'
       AND occurred_at <  TIMESTAMPTZ '2030-08-01 00:00:00+00'
       AND external_transaction_id LIKE 'qa-%';

    DELETE FROM bank_operation_keys
     WHERE user_id = v_user
       AND occurred_at >= TIMESTAMPTZ '2030-01-01 00:00:00+00'
       AND occurred_at <  TIMESTAMPTZ '2030-08-01 00:00:00+00'
       AND external_transaction_id LIKE 'qa-%';

    DELETE FROM notifications
     WHERE user_id = v_user
       AND period_month >= DATE '2030-01-01'
       AND period_month <  DATE '2030-08-01';

    DELETE FROM budgets
     WHERE user_id = v_user
       AND period_start >= DATE '2030-01-01'
       AND period_start <  DATE '2030-08-01';

    DELETE FROM transaction_sync_runs
     WHERE user_id = v_user
       AND period_month >= DATE '2030-01-01'
       AND period_month <  DATE '2030-08-01';

    DELETE FROM transaction_classification_rules
     WHERE user_id = v_user
       AND name LIKE 'QA %';

    ---------------------------------------------------------------------------
    -- 4. Категория, которая станет недоступной (для сценария
    --    CATEGORY_UNAVAILABLE в автоклассификации)
    ---------------------------------------------------------------------------
    SELECT c.id INTO v_archived
      FROM categories c
     WHERE c.user_id = v_user
       AND c.category_type = 'EXPENSE'
       AND lower(c.name) = lower('QA Archived');

    IF v_archived IS NULL THEN
        INSERT INTO categories (user_id, name, category_type, is_system, is_active)
        VALUES (v_user, 'QA Archived', 'EXPENSE', FALSE, TRUE)
        RETURNING id INTO v_archived;
    ELSE
        UPDATE categories SET is_active = TRUE, updated_at = CURRENT_TIMESTAMP
         WHERE id = v_archived;
    END IF;

    ---------------------------------------------------------------------------
    -- 5. Правила автоклассификации (публичного API для правил в проекте нет)
    ---------------------------------------------------------------------------
    -- Приоритет и порядок проверки в OperationClassifier: MERCHANT_EQUALS,
    -- MCC_EQUALS, DESCRIPTION_CONTAINS (независимо от priority), затем priority.
    INSERT INTO transaction_classification_rules
        (user_id, name, match_type, match_value, category_id, priority, is_active)
    VALUES
        (v_user, 'QA rule merchant coffee',   'MERCHANT_EQUALS',      'QA Coffee',  v_groceries, 10, TRUE),
        (v_user, 'QA rule mcc fuel',          'MCC_EQUALS',           '5812',       v_transport, 20, TRUE),
        (v_user, 'QA rule description book',  'DESCRIPTION_CONTAINS', 'qa-book',    v_groceries, 30, TRUE),
        (v_user, 'QA rule archived category', 'MERCHANT_EQUALS',      'QA Archived Shop', v_archived, 40, TRUE);

    -- Категория деактивируется ПОСЛЕ создания правила: классификатор вернёт
    -- CATEGORY_UNAVAILABLE, а не назначит операцию.
    UPDATE categories SET is_active = FALSE, updated_at = CURRENT_TIMESTAMP
     WHERE id = v_archived;

    ---------------------------------------------------------------------------
    -- 6. Бюджеты на выделенные месяцы
    ---------------------------------------------------------------------------
    -- 2030-02: только источник objectUrl для read-сценариев уведомлений.
    INSERT INTO budgets (user_id, period_start, period_end, planned_income,
                         total_expense_limit, currency_code, budget_status, version)
    VALUES (v_user, DATE '2030-02-01', DATE '2030-03-01', 2000, 2000, 'RUB', 'ACTIVE', 1)
    RETURNING id INTO v_budget;

    INSERT INTO budget_category_allocations
        (budget_id, category_id, allocation_amount, allocation_percentage)
    VALUES
        (v_budget, v_groceries, 1000, 50.00),
        (v_budget, v_transport, 1000, 50.00);

    -- 2030-03: лимиты для проверки порогов 80/100 (по 500 RUB на категорию).
    INSERT INTO budgets (user_id, period_start, period_end, planned_income,
                         total_expense_limit, currency_code, budget_status, version)
    VALUES (v_user, DATE '2030-03-01', DATE '2030-04-01', 1000, 1000, 'RUB', 'ACTIVE', 1)
    RETURNING id INTO v_budget;

    INSERT INTO budget_category_allocations
        (budget_id, category_id, allocation_amount, allocation_percentage)
    VALUES
        (v_budget, v_groceries, 500, 50.00),
        (v_budget, v_transport, 500, 50.00);

    -- 2030-04: бюджет для проверки пересчёта статистики после автоклассификации.
    INSERT INTO budgets (user_id, period_start, period_end, planned_income,
                         total_expense_limit, currency_code, budget_status, version)
    VALUES (v_user, DATE '2030-04-01', DATE '2030-05-01', 10000, 10000, 'RUB', 'ACTIVE', 1)
    RETURNING id INTO v_budget;

    INSERT INTO budget_category_allocations
        (budget_id, category_id, allocation_amount, allocation_percentage)
    VALUES
        (v_budget, v_groceries, 10000, 100.00);

    ---------------------------------------------------------------------------
    -- 7. Фикстуры уведомлений для read-сценариев (коллекция 18)
    ---------------------------------------------------------------------------
    INSERT INTO notifications
        (id, user_id, notification_type, title, message, category_id,
         period_month, threshold, spent_amount, limit_amount)
    VALUES
        ('00000000-0000-4000-8000-000000000181', v_user, 'LIMIT_80',
         'Лимит расходов', 'QA fixture: 80% QA Groceries',
         v_groceries, DATE '2030-02-01', 80, 800, 1000),
        ('00000000-0000-4000-8000-000000000182', v_user, 'LIMIT_100',
         'Лимит расходов', 'QA fixture: 100% QA Groceries',
         v_groceries, DATE '2030-02-01', 100, 1000, 1000),
        ('00000000-0000-4000-8000-000000000183', v_user, 'LIMIT_80',
         'Лимит расходов', 'QA fixture: 80% QA Transport',
         v_transport, DATE '2030-02-01', 80, 900, 1000);

    ---------------------------------------------------------------------------
    -- 8. Push-фикстура для коллекции 22 (нужен push-enabled профиль)
    ---------------------------------------------------------------------------
    INSERT INTO notification_recipients (user_id, recipient_id)
    VALUES (v_user, 'qa-push-recipient-1')
    ON CONFLICT (user_id) DO UPDATE SET recipient_id = EXCLUDED.recipient_id;

    INSERT INTO notifications
        (id, user_id, notification_type, title, message, category_id,
         period_month, threshold, spent_amount, limit_amount)
    VALUES
        ('00000000-0000-4000-8000-000000000191', v_user, 'LIMIT_80',
         'Лимит расходов', 'QA push fixture', v_groceries,
         DATE '2030-07-01', 80, 800, 1000);

    INSERT INTO notification_outbox (notification_id, recipient_id, next_attempt_at)
    VALUES ('00000000-0000-4000-8000-000000000191', 'qa-push-recipient-1', CURRENT_TIMESTAMP);

    ---------------------------------------------------------------------------
    -- 9. Подключение к Same Bank с невалидными операциями (коллекция 08)
    ---------------------------------------------------------------------------
    -- Для ext-user-invalid Same Bank отдаёт 3 валидные и 4 невалидные операции:
    -- это даёт детерминированный PARTIAL_SUCCESS.
    INSERT INTO bank_connections
        (user_id, provider_code, external_account_id, external_user_id, connection_status)
    VALUES (v_user, 'SAME_BANK', 'ext-user-invalid', 'ext-user-invalid', 'ACTIVE')
    ON CONFLICT (user_id, provider_code, external_account_id)
    DO UPDATE SET external_user_id = EXCLUDED.external_user_id,
                  connection_status = EXCLUDED.connection_status,
                  updated_at = CURRENT_TIMESTAMP;

    ---------------------------------------------------------------------------
    -- 10. Контроль
    ---------------------------------------------------------------------------
    SELECT count(*) INTO v_count
      FROM notifications
     WHERE user_id = v_user
       AND period_month = DATE '2030-02-01';
    IF v_count <> 3 THEN
        RAISE EXCEPTION 'Ожидалось 3 fixture-уведомления за 2030-02, найдено %', v_count;
    END IF;

    SELECT count(*) INTO v_count
      FROM transaction_classification_rules
     WHERE user_id = v_user AND name LIKE 'QA %';
    IF v_count <> 4 THEN
        RAISE EXCEPTION 'Ожидалось 4 QA-правила классификации, найдено %', v_count;
    END IF;

    RAISE NOTICE 'QA scenarios ready for user % (other user id=%)', v_email, v_other;
END;
$$;

\echo '== QA scenarios: dedicated months =='
SELECT period_month, count(*) AS notifications
  FROM notifications
 WHERE user_id = (SELECT id FROM users WHERE lower(email) = lower(:'qa_email'))
   AND period_month >= DATE '2030-01-01'
   AND period_month <  DATE '2030-08-01'
 GROUP BY period_month
 ORDER BY period_month;

\echo '== QA scenarios: classification rules =='
SELECT r.name, r.match_type, r.match_value, c.name AS category, c.is_active
  FROM transaction_classification_rules r
  JOIN categories c ON c.id = r.category_id
 WHERE r.user_id = (SELECT id FROM users WHERE lower(email) = lower(:'qa_email'))
   AND r.name LIKE 'QA %'
 ORDER BY r.name;

\echo '== QA scenarios: budgets =='
SELECT b.period_start, b.planned_income, b.total_expense_limit
  FROM budgets b
 WHERE b.user_id = (SELECT id FROM users WHERE lower(email) = lower(:'qa_email'))
   AND b.period_start >= DATE '2030-01-01'
   AND b.period_start <  DATE '2030-08-01'
 ORDER BY b.period_start;

\echo '== QA scenarios: bank connection for invalid sync =='
SELECT bc.id AS invalid_connection_id, bc.external_user_id, bc.connection_status
  FROM bank_connections bc
 WHERE bc.user_id = (SELECT id FROM users WHERE lower(email) = lower(:'qa_email'))
   AND bc.provider_code = 'SAME_BANK'
   AND bc.external_account_id = 'ext-user-invalid';

\echo '== QA scenarios: prepare done =='
