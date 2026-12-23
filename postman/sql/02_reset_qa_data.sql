-- =============================================================================
-- 02_reset_qa_data.sql — сброс изменяемых QA-данных для повторного прогона
-- =============================================================================
-- Зачем: коллекции 04–07 создают цель и завершают её, а 12–14 создают бюджет
-- текущего месяца. Повторный прогон на той же БД упадёт на предусловиях
-- (уникальность бюджета на период, статус COMPLETED у цели).
--
-- Что удаляется (только для указанного QA-пользователя):
--   * все бюджеты пользователя (аллокации удаляются каскадно);
--   * цели с именем 'QA накопительная цель' (взносы удаляются каскадно).
--
-- Что НЕ удаляется: пользователь, категории, банковское подключение и
-- импортированные транзакции — синхронизация в коллекции 08 проверяет
-- дедупликацию на повторном прогоне.
--
-- Запуск:
--   docker compose exec -T postgres psql -U smart_budget -d smart_budget \
--     -v ON_ERROR_STOP=1 -v qa_email=admin@example.com \
--     -f - < postman/sql/02_reset_qa_data.sql
-- =============================================================================

\set ON_ERROR_STOP on

\echo '== QA dataset: reset start =='

-- Нужно для DO-блока: внутри dollar-quoted строк psql-переменные не подставляются,
-- поэтому значение передаём в сессию PostgreSQL через set_config.
SELECT set_config('qa.email', :'qa_email', false) AS _email;

DO $$
DECLARE
    v_email   text := btrim(current_setting('qa.email', true));
    v_user_id uuid;
    v_budgets integer;
    v_goals   integer;
BEGIN
    IF v_email IS NULL OR v_email = '' THEN
        RAISE EXCEPTION 'Не задан :qa_email (psql -v qa_email=<email>)';
    END IF;

    SELECT u.id INTO v_user_id
      FROM users u
     WHERE lower(u.email) = lower(v_email);

    IF v_user_id IS NULL THEN
        -- На чистой БД сбрасывать нечего: не мешаем 00_prepare_dataset.sql
        -- выдать точную ошибку про bootstrap-пользователя.
        RAISE NOTICE 'Пользователь % не найден — сброс пропущен', v_email;
        RETURN;
    END IF;

    DELETE FROM budgets
     WHERE user_id = v_user_id;
    GET DIAGNOSTICS v_budgets = ROW_COUNT;

    DELETE FROM savings_goals
     WHERE user_id = v_user_id
       AND name = 'QA накопительная цель';
    GET DIAGNOSTICS v_goals = ROW_COUNT;

    RAISE NOTICE 'Удалено бюджетов: %, QA-целей: %', v_budgets, v_goals;
END;
$$;

\echo '== QA dataset: reset done =='
