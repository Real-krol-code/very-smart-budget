# Подготовка тестовых данных PostgreSQL

Выполнить после запуска Docker Compose, успешных Flyway-миграций и создания bootstrap пользователя. SQL рассчитан на пользователя `admin@example.com`; при другом email замените значение в `WHERE`.

## 1. Проверить пользователя

```sql
SELECT id, email, account_status
FROM users
WHERE lower(email) = lower('admin@example.com');
```

Должна вернуться ровно одна строка со статусом `ACTIVE`.

## 2. Создать две активные категории EXPENSE

У контроллера категорий есть только GET. Метод создания категории отсутствует. Поэтому для тестов `PUT /v1/transactions/{transactionId}/category` и бюджетов создайте две категории напрямую:

```sql
INSERT INTO categories (id, user_id, name, category_type, is_system, is_active)
SELECT gen_random_uuid(), u.id, 'QA Groceries', 'EXPENSE', FALSE, TRUE
FROM users u
WHERE lower(u.email) = lower('admin@example.com')
  AND NOT EXISTS (
      SELECT 1 FROM categories c
      WHERE c.user_id = u.id AND lower(c.name) = lower('QA Groceries')
        AND c.category_type = 'EXPENSE'
  );

INSERT INTO categories (id, user_id, name, category_type, is_system, is_active)
SELECT gen_random_uuid(), u.id, 'QA Transport', 'EXPENSE', FALSE, TRUE
FROM users u
WHERE lower(u.email) = lower('admin@example.com')
  AND NOT EXISTS (
      SELECT 1 FROM categories c
      WHERE c.user_id = u.id AND lower(c.name) = lower('QA Transport')
        AND c.category_type = 'EXPENSE'
  );
```

Проверить результат:

```sql
SELECT id, name, category_type, is_active
FROM categories
WHERE user_id = (SELECT id FROM users WHERE lower(email) = lower('admin@example.com'))
  AND category_type = 'EXPENSE'
  AND is_active
ORDER BY name;
```

В Postman выполните коллекцию `10 — GET /v1/categories`; она сохранит первые два id как `firstCategoryId` и `secondCategoryId`.

## 3. Создать активное банковское подключение Same Bank

В этой ветке нет API для создания bank connection. Синхронизация требует активную запись `bank_connections` с провайдером `SAME_BANK`, а SameBankClient использует `external_account_id` как id внешнего пользователя для обращения к Same Bank. Для демоданных используйте `ext-user-1` в обоих полях:

```sql
INSERT INTO bank_connections (
    id,
    user_id,
    provider_code,
    external_account_id,
    external_user_id,
    connection_status
)
SELECT
    gen_random_uuid(),
    u.id,
    'SAME_BANK',
    'ext-user-1',
    'ext-user-1',
    'ACTIVE'
FROM users u
WHERE lower(u.email) = lower('admin@example.com')
ON CONFLICT (user_id, provider_code, external_account_id)
DO UPDATE SET
    external_user_id = EXCLUDED.external_user_id,
    connection_status = 'ACTIVE',
    updated_at = CURRENT_TIMESTAMP
RETURNING id, user_id, provider_code, external_account_id, external_user_id, connection_status;
```

Скопируйте `id` из результата в переменную Postman `connectionId`.

Проверить связь:

```sql
SELECT id, user_id, provider_code, external_account_id, external_user_id, connection_status
FROM bank_connections
WHERE user_id = (SELECT id FROM users WHERE lower(email) = lower('admin@example.com'))
  AND provider_code = 'SAME_BANK';
```

## 4. Подготовка транзакций

После SQL-подготовки подключения выполните Postman-коллекцию синхронизации `14 — POST /v1/sync/bank-connections/{connectionId}`. Same Bank при запуске создаёт 120 демоопераций за текущий UTC-месяц для `ext-user-1`. Backend импортирует их в таблицу `transactions`.

Проверка:

```sql
SELECT COUNT(*) AS qa_transactions
FROM transactions
WHERE user_id = (SELECT id FROM users WHERE lower(email) = lower('admin@example.com'))
  AND occurred_at >= date_trunc('month', CURRENT_TIMESTAMP AT TIME ZONE 'UTC') AT TIME ZONE 'UTC'
  AND occurred_at < (date_trunc('month', CURRENT_TIMESTAMP AT TIME ZONE 'UTC') + interval '1 month') AT TIME ZONE 'UTC';
```

Затем выполните коллекцию `07 — GET /v1/transactions`; она сохранит `transactionId` и `transactionVersion`.

## 5. Очистка данных для повторного прогона

Следующие операции разрушают тестовые данные. Выполняйте только для QA-пользователя и после сохранения нужных результатов.

Сбросить бюджет текущего месяца:

```sql
DELETE FROM budgets
WHERE user_id = (SELECT id FROM users WHERE lower(email) = lower('admin@example.com'))
  AND period_start = date_trunc('month', CURRENT_DATE)::date;
```

Внешний ключ `budget_category_allocations.budget_id` удаляет allocations каскадно.

Удалить тестовые цели (вместе с взносами благодаря ON DELETE CASCADE):

```sql
DELETE FROM savings_goals
WHERE user_id = (SELECT id FROM users WHERE lower(email) = lower('admin@example.com'))
  AND name = 'QA накопительная цель';
```

Если нужно сбросить тестовое банковское подключение и связанные импортированные транзакции — учитывайте, что оно может ссылаться на реальные тестовые операции. Удалять можно только после выгрузки/сохранения отчёта. В обычном повторном прогоне это не требуется: повторная синхронизация предусмотрена для проверки дедупликации.

## 6. Данные для коллекций 17–23

Для новых коллекций используется отдельный идемпотентный скрипт:

```powershell
docker compose exec -T postgres psql -U smart_budget -d smart_budget `
  -v ON_ERROR_STOP=1 -v qa_email=admin@example.com `
  -f - < postman/sql/03_prepare_scenarios.sql
```

Он создаёт:

- второго пользователя `qa-other@example.com` (тот же пароль, что у QA-пользователя) —
  для проверок изоляции доступа;
- изолированные данные в месяцах `2030-01…2030-07`;
- бюджеты и фикстуры уведомлений (`…0181`, `…0182`, `…0183`, push-фикстура `…0191`);
- четыре правила автоклассификации и неактивную категорию `QA Archived`;
- подключение Same Bank `ext-user-invalid` для сценария частичной ошибки.

Скрипт удаляет только операции с внешними id `qa-*` в выделенных месяцах этого
QA-пользователя, поэтому его можно запускать перед каждым прогоном. При автоматическом
прогоне (`node postman/scripts/qa-run.mjs run`) он выполняется сам, а `connectionId`
и `invalidConnectionId` подставляются в окружение.
