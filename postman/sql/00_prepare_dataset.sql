-- =============================================================================
-- 00_prepare_dataset.sql — автоматическая подготовка набора данных для Postman
-- =============================================================================
-- Назначение: идемпотентно создать предусловия, которых нет в API этой ветки:
--   1) проверить, что bootstrap-пользователь существует и активен;
--   2) две активные пользовательские категории расходов (QA Groceries/QA Transport);
--   3) активное банковское подключение SAME_BANK к демо-пользователю Same Bank.
--
-- Запуск (обычно выполняется через scripts/qa-run.mjs, вручную — так):
--   docker compose exec -T postgres psql -U smart_budget -d smart_budget \
--     -v ON_ERROR_STOP=1 -v qa_email=admin@example.com -v external_user_id=ext-user-1 \
--     -f - < postman/sql/00_prepare_dataset.sql
--
-- Параметры psql (обязательные):
--   :qa_email          — email пользователя, под которым логинится Postman
--   :external_user_id  — внешний id пользователя в Same Bank (для demo: ext-user-1)
--
-- Скрипт НЕ меняет структуру БД и НЕ трогает данные других пользователей.
-- Повторный запуск не создаёт дублей.
-- =============================================================================

\set ON_ERROR_STOP on

\echo '== QA dataset: prepare start =='

-- Передаём psql-переменные в сессию PostgreSQL, чтобы использовать их внутри
-- DO-блока (в dollar-quoted строках подстановка :'var' не работает).
SELECT set_config('qa.email', :'qa_email', false) AS _email,
       set_config('qa.external_user_id', :'external_user_id', false) AS _ext_user;

DO $$
DECLARE
    v_email     text := btrim(current_setting('qa.email', true));
    v_ext_user  text := btrim(current_setting('qa.external_user_id', true));
    v_user_id   uuid;
    v_count     integer;
BEGIN
    IF v_email IS NULL OR v_email = '' THEN
        RAISE EXCEPTION 'Не задан :qa_email (psql -v qa_email=<email>)';
    END IF;
    IF v_ext_user IS NULL OR v_ext_user = '' THEN
        RAISE EXCEPTION 'Не задан :external_user_id';
    END IF;

    -- 1. Bootstrap-пользователь -------------------------------------------------
    SELECT u.id
      INTO v_user_id
      FROM users u
     WHERE lower(u.email) = lower(v_email)
       AND u.account_status = 'ACTIVE';

    IF v_user_id IS NULL THEN
        RAISE EXCEPTION
            'Пользователь % не найден или не ACTIVE. Проверьте APP_BOOTSTRAP_ENABLED=true, APP_BOOTSTRAP_USER_EMAIL/PASSWORD и SPRING_PROFILES_ACTIVE=local, затем перезапустите backend.',
            v_email;
    END IF;

    RAISE NOTICE 'QA user: % (id=%)', v_email, v_user_id;

    -- 2. Категории расходов -----------------------------------------------------
    -- API создания категорий в этой ветке нет, поэтому создаём их напрямую.
    INSERT INTO categories (user_id, name, category_type, is_system, is_active)
    SELECT v_user_id, 'QA Groceries', 'EXPENSE', FALSE, TRUE
     WHERE NOT EXISTS (
           SELECT 1
             FROM categories c
            WHERE c.user_id = v_user_id
              AND lower(c.name) = lower('QA Groceries')
              AND c.category_type = 'EXPENSE'
     );

    INSERT INTO categories (user_id, name, category_type, is_system, is_active)
    SELECT v_user_id, 'QA Transport', 'EXPENSE', FALSE, TRUE
     WHERE NOT EXISTS (
           SELECT 1
             FROM categories c
            WHERE c.user_id = v_user_id
              AND lower(c.name) = lower('QA Transport')
              AND c.category_type = 'EXPENSE'
     );

    -- Если категории были деактивированы предыдущим прогоном — вернуть в строй.
    UPDATE categories c
       SET is_active = TRUE,
           updated_at = CURRENT_TIMESTAMP
     WHERE c.user_id = v_user_id
       AND c.category_type = 'EXPENSE'
       AND lower(c.name) IN (lower('QA Groceries'), lower('QA Transport'))
       AND c.is_active = FALSE;

    -- 3. Банковское подключение -------------------------------------------------
    INSERT INTO bank_connections (
        user_id, provider_code, external_account_id, external_user_id, connection_status
    )
    VALUES (v_user_id, 'SAME_BANK', v_ext_user, v_ext_user, 'ACTIVE')
    ON CONFLICT (user_id, provider_code, external_account_id)
    DO UPDATE SET
        external_user_id  = EXCLUDED.external_user_id,
        connection_status = 'ACTIVE',
        updated_at        = CURRENT_TIMESTAMP;

    -- Контроль: ровно две (или более) активные EXPENSE-категории и одно подключение.
    SELECT count(*)
      INTO v_count
      FROM categories c
     WHERE c.user_id = v_user_id
       AND c.category_type = 'EXPENSE'
       AND c.is_active;

    IF v_count < 2 THEN
        RAISE EXCEPTION 'Ожидалось минимум 2 активные EXPENSE-категории, найдено %', v_count;
    END IF;

    SELECT count(*)
      INTO v_count
      FROM bank_connections bc
     WHERE bc.user_id = v_user_id
       AND bc.provider_code = 'SAME_BANK'
       AND bc.connection_status = 'ACTIVE';

    IF v_count = 0 THEN
        RAISE EXCEPTION 'Активное подключение SAME_BANK не создано';
    END IF;

    RAISE NOTICE 'QA dataset ready: categories >= 2, active SAME_BANK connection present';
END;
$$;

\echo '== QA dataset: categories =='
SELECT c.id,
       c.name,
       c.category_type,
       c.is_active
  FROM categories c
 WHERE c.user_id = (SELECT u.id FROM users u WHERE lower(u.email) = lower(:'qa_email'))
   AND c.category_type = 'EXPENSE'
   AND c.is_active
 ORDER BY c.name;

\echo '== QA dataset: bank connection (connectionId для Postman) =='
SELECT bc.id            AS connection_id,
       bc.provider_code,
       bc.external_account_id,
       bc.external_user_id,
       bc.connection_status
  FROM bank_connections bc
 WHERE bc.user_id = (SELECT u.id FROM users u WHERE lower(u.email) = lower(:'qa_email'))
   AND bc.provider_code = 'SAME_BANK'
   AND bc.external_account_id = :'external_user_id';

\echo '== QA dataset: prepare done =='
