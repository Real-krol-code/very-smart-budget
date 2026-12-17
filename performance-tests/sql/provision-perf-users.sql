-- =============================================================================
-- provision-perf-users.sql — отдельные тестовые учётные записи для записи/нагрузки
-- =============================================================================
-- Создаёт (или обновляет) N пользователей с BCrypt-хешами (pgcrypto) и двумя
-- активными EXPENSE-категориями каждому. Нужны для BudgetSimulation/GoalSimulation,
-- когда PERF_USERS > 1: у каждого виртуального пользователя должен быть свой
-- аккаунт и свои данные.
--
-- Это инструмент только для выделенной тестовой БД (не production!).
-- Пароль передаётся параметром psql и не хранится в репозитории. После
-- создания сформируйте НЕ коммитируемый CSV с заголовком login,password
-- (см. performance-tests/README.md) и укажите его в PERF_USERS_FILE.
--
-- Параметры psql:
--   :perf_email_prefix  — локальная часть email, [a-z0-9.-], например perf-load
--   :perf_user_count    — количество пользователей (1..500)
--   :perf_password      — общий пароль для этих тестовых аккаунтов, 12..72 байт
--
-- Пример:
--   docker exec -i vsb-perf-db psql -U perf_user -d smart_budget_perf \
--     -v ON_ERROR_STOP=1 -v perf_email_prefix=perf-load -v perf_user_count=25 \
--     -v perf_password="$PERF_TEST_PASSWORD" -f - < performance-tests/sql/provision-perf-users.sql
-- =============================================================================

\set ON_ERROR_STOP on

CREATE EXTENSION IF NOT EXISTS pgcrypto;

-- Do not SELECT the password value: psql would echo it into the terminal/log.
SELECT set_config('perf.email_prefix', :'perf_email_prefix', false) IS NOT NULL AS _prefix_set,
       set_config('perf.user_count', :'perf_user_count', false) IS NOT NULL AS _count_set;
SELECT set_config('perf.password', :'perf_password', false) IS NOT NULL AS _password_set;

DO $$
DECLARE
    v_prefix   text := lower(btrim(current_setting('perf.email_prefix', true)));
    v_count    integer;
    v_password text := current_setting('perf.password', true);
    v_email    text;
    v_user_id  uuid;
    i          integer;
BEGIN
    IF v_prefix IS NULL OR v_prefix !~ '^[a-z0-9][a-z0-9.-]*$' THEN
        RAISE EXCEPTION 'perf_email_prefix must match [a-z0-9][a-z0-9.-]*; got: %', v_prefix;
    END IF;
    IF v_prefix LIKE '%@example.test' THEN
        RAISE EXCEPTION 'Pass only the local part, without @example.test';
    END IF;
    BEGIN
        v_count := btrim(current_setting('perf.user_count', true))::int;
    EXCEPTION WHEN others THEN
        RAISE EXCEPTION 'perf_user_count must be an integer from 1 to 500';
    END;
    IF v_count IS NULL OR v_count < 1 OR v_count > 500 THEN
        RAISE EXCEPTION 'perf_user_count must be from 1 to 500';
    END IF;
    IF v_password IS NULL OR char_length(v_password) < 12
       OR octet_length(v_password) > 72 THEN
        RAISE EXCEPTION 'perf_password must be 12..72 bytes (BCrypt limit)';
    END IF;

    FOR i IN 1..v_count LOOP
        v_email := v_prefix || lpad(i::text, 3, '0') || '@example.test';

        SELECT u.id INTO v_user_id FROM users u WHERE lower(u.email) = v_email;
        IF v_user_id IS NULL THEN
            INSERT INTO users (email, password_hash, account_status)
            VALUES (v_email, crypt(v_password, gen_salt('bf', 12)), 'ACTIVE')
            RETURNING id INTO v_user_id;
        ELSE
            UPDATE users
               SET password_hash = crypt(v_password, gen_salt('bf', 12)),
                   account_status = 'ACTIVE',
                   updated_at = CURRENT_TIMESTAMP
             WHERE id = v_user_id;
        END IF;

        INSERT INTO categories (user_id, name, category_type, is_system, is_active)
        VALUES (v_user_id, 'Perf Groceries', 'EXPENSE', FALSE, TRUE)
        ON CONFLICT DO NOTHING;
        INSERT INTO categories (user_id, name, category_type, is_system, is_active)
        VALUES (v_user_id, 'Perf Transport', 'EXPENSE', FALSE, TRUE)
        ON CONFLICT DO NOTHING;
        UPDATE categories SET is_active = TRUE, updated_at = CURRENT_TIMESTAMP
         WHERE user_id = v_user_id
           AND lower(name) IN (lower('Perf Groceries'), lower('Perf Transport'))
           AND category_type = 'EXPENSE' AND is_active = FALSE;
    END LOOP;

    RAISE NOTICE 'Provisioned % performance users with prefix %', v_count, v_prefix;
END;
$$;

SELECT u.email
  FROM users u
 WHERE lower(u.email) LIKE lower(current_setting('perf.email_prefix', true)) || '%@example.test'
 ORDER BY u.email;

\echo '== performance users provisioned =='
