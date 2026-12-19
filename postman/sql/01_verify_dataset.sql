-- =============================================================================
-- 01_verify_dataset.sql — проверка набора данных перед прогоном Postman
-- =============================================================================
-- Read-only. Возвращает таблицу проверок и падает (ON_ERROR_STOP), если
-- критичное предусловие не выполнено, — чтобы CI не запускал API-тесты
-- на неготовом окружении.
--
-- Запуск:
--   docker compose exec -T postgres psql -U smart_budget -d smart_budget \
--     -v ON_ERROR_STOP=1 -v qa_email=admin@example.com \
--     -f - < postman/sql/01_verify_dataset.sql
-- =============================================================================

\set ON_ERROR_STOP on

\echo '== QA dataset: verify =='

-- Нужно для DO-блока: внутри dollar-quoted строк psql-переменные не подставляются.
SELECT set_config('qa.email', :'qa_email', false) AS _email;

WITH checks AS (
    SELECT 1 AS n,
           'Пользователь существует и ACTIVE'::text AS check_name,
           1 AS expected,
           (SELECT count(*)
              FROM users u
             WHERE lower(u.email) = lower(:'qa_email')
               AND u.account_status = 'ACTIVE') AS actual
    UNION ALL
    SELECT 2,
           'Активные пользовательские EXPENSE-категории (>= 2)',
           2,
           (SELECT count(*)
              FROM categories c
              JOIN users u ON u.id = c.user_id
             WHERE lower(u.email) = lower(:'qa_email')
               AND c.category_type = 'EXPENSE'
               AND c.is_active
               AND c.is_system = FALSE)
    UNION ALL
    SELECT 3,
           'Активное подключение SAME_BANK',
           1,
           (SELECT count(*)
              FROM bank_connections bc
              JOIN users u ON u.id = bc.user_id
             WHERE lower(u.email) = lower(:'qa_email')
               AND bc.provider_code = 'SAME_BANK'
               AND bc.connection_status = 'ACTIVE')
    UNION ALL
    SELECT 4,
           'Flyway-миграции применены (V10)',
           1,
           (SELECT count(*)
              FROM flyway_schema_history h
             WHERE h."version" = '10'
               AND h.success)
)
SELECT n AS "#",
       check_name AS "проверка",
       expected   AS "ожидается",
       actual     AS "факт",
       CASE WHEN actual >= expected THEN 'PASS' ELSE 'FAIL' END AS "статус"
  FROM checks
 ORDER BY n;

DO $$
DECLARE
    v_email    text := btrim(current_setting('qa.email', true));
    v_failures text;
BEGIN
    IF v_email IS NULL OR v_email = '' THEN
        RAISE EXCEPTION 'Не задан :qa_email (psql -v qa_email=<email>)';
    END IF;

    SELECT string_agg(x.check_name, '; ' ORDER BY x.n)
      INTO v_failures
      FROM (
            SELECT 1 AS n, 'пользователь не ACTIVE'::text AS check_name
             WHERE NOT EXISTS (
                   SELECT 1 FROM users u
                    WHERE lower(u.email) = lower(v_email)
                      AND u.account_status = 'ACTIVE')
            UNION ALL
            SELECT 2, 'меньше двух активных EXPENSE-категорий'
             WHERE (SELECT count(*)
                      FROM categories c
                      JOIN users u ON u.id = c.user_id
                     WHERE lower(u.email) = lower(v_email)
                       AND c.category_type = 'EXPENSE'
                       AND c.is_active
                       AND c.is_system = FALSE) < 2
            UNION ALL
            SELECT 3, 'нет активного подключения SAME_BANK'
             WHERE (SELECT count(*)
                      FROM bank_connections bc
                      JOIN users u ON u.id = bc.user_id
                     WHERE lower(u.email) = lower(v_email)
                       AND bc.provider_code = 'SAME_BANK'
                       AND bc.connection_status = 'ACTIVE') = 0
           ) x
     ;

    IF v_failures IS NOT NULL THEN
        RAISE EXCEPTION 'QA dataset не готов: %', v_failures;
    END IF;
END;
$$;

\echo '== QA dataset: verify OK =='
