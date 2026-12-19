-- =============================================================================
-- cleanup-performance-data.sql — очистка изменяемых данных тестовых пользователей
-- =============================================================================
-- Удаляет бюджеты, цели (вместе с взносами), идемпотентные записи, уведомления,
-- операции и банковские подключения пользователей, чей email начинается с
-- :perf_email_prefix. Категории и сами пользователи остаются для повторного
-- прогона. Запускать только на выделенной тестовой БД: скрипт удаляет все
-- перечисленные данные подходящих пользователей без фильтра по имени.
--
-- Параметр psql:
--   :perf_email_prefix — локальная часть email (минимум 4 символа), например
--                        perf-load или perf-bootstrap
--
-- Пример:
--   docker exec -i vsb-perf-db psql -U perf_user -d smart_budget_perf \
--     -v ON_ERROR_STOP=1 -v perf_email_prefix=perf-load \
--     -f - < performance-tests/sql/cleanup-performance-data.sql
-- =============================================================================

\set ON_ERROR_STOP on

SELECT set_config('perf.email_prefix', :'perf_email_prefix', false) AS _prefix;

DO $$
DECLARE
    v_prefix     text := lower(btrim(current_setting('perf.email_prefix', true)));
    v_users      integer;
    v_budgets    integer;
    v_goals      integer;
    v_idem       integer;
    v_notifs     integer;
    v_tx         integer;
    v_connections integer;
BEGIN
    IF v_prefix IS NULL OR char_length(v_prefix) < 4
       OR v_prefix !~ '^[a-z0-9][a-z0-9.-]+$' THEN
        RAISE EXCEPTION 'perf_email_prefix must be at least 4 chars matching [a-z0-9][a-z0-9.-]+';
    END IF;

    SELECT count(*) INTO v_users FROM users u
     WHERE lower(u.email) LIKE v_prefix || '%@example.test';
    IF v_users = 0 THEN
        RAISE NOTICE 'No test users found for prefix %; nothing to clean', v_prefix;
        RETURN;
    END IF;

    DELETE FROM budgets b
     WHERE EXISTS (SELECT 1 FROM users u
                    WHERE u.id = b.user_id
                      AND lower(u.email) LIKE v_prefix || '%@example.test');
    GET DIAGNOSTICS v_budgets = ROW_COUNT;

    DELETE FROM savings_goals g
     WHERE EXISTS (SELECT 1 FROM users u
                    WHERE u.id = g.user_id
                      AND lower(u.email) LIKE v_prefix || '%@example.test');
    GET DIAGNOSTICS v_goals = ROW_COUNT;

    DELETE FROM idempotency_records r
     WHERE EXISTS (SELECT 1 FROM users u
                    WHERE u.id = r.user_id
                      AND lower(u.email) LIKE v_prefix || '%@example.test');
    GET DIAGNOSTICS v_idem = ROW_COUNT;

    DELETE FROM notifications n
     WHERE EXISTS (SELECT 1 FROM users u
                    WHERE u.id = n.user_id
                      AND lower(u.email) LIKE v_prefix || '%@example.test');
    GET DIAGNOSTICS v_notifs = ROW_COUNT;

    DELETE FROM transactions t
     WHERE EXISTS (SELECT 1 FROM users u
                    WHERE u.id = t.user_id
                      AND lower(u.email) LIKE v_prefix || '%@example.test');
    GET DIAGNOSTICS v_tx = ROW_COUNT;

    DELETE FROM bank_connections bc
     WHERE EXISTS (SELECT 1 FROM users u
                    WHERE u.id = bc.user_id
                      AND lower(u.email) LIKE v_prefix || '%@example.test');
    GET DIAGNOSTICS v_connections = ROW_COUNT;

    RAISE NOTICE 'Cleaned prefix %: users=%, budgets=%, goals=%, idempotency=%, notifications=%, transactions=%, bank_connections=%',
        v_prefix, v_users, v_budgets, v_goals, v_idem, v_notifs, v_tx, v_connections;
END;
$$;

\echo '== performance data cleaned =='
