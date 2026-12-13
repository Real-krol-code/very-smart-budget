# Postman — чек-лист коллекции Finance App

> **Артефакт:** чек-листы API-коллекций Postman, подготовки набора данных PostgreSQL, CI-пайплайна, а также журналы ручного прогона и дефектов.
>
> **Источник:** `postman/collections` — **17** коллекций, **68** запросов, **100** проверок.
> **Сгенерировано:** 2026-12-13 08:38:38 (UTC).
>
> **Результаты прогона:** `run-2026-12-13_08-38-10` — **PASS** · 17 коллекций · 68 запросов · 100 проверок · упало: 0 · 15.5 с.
> **Окружение:** `Finance App — local` · baseUrl `http://localhost:8080` · connectionId `4286cf46-9bc9-4cdc-9cd7-3489944b5b74` · прогон 2026-12-13T08:38:26.264Z.
>
> Файл генерируется автоматически из коллекций и переменных окружения. Для ручного заполнения используйте чекбоксы и журналы (разделы 8–9). Для обновления после правок коллекций: `npm run checklist`.
> Статусы ниже заполнены из результата автоматического прогона; перегенерировать с результатами: `npm run checklist -- --results reports/run-2026-12-13_08-38-10`.

## 1. Назначение и как пользоваться

Документ описывает полный набор проверок системы Finance App (ветка `featue/goals`) и служит чек-листом для ручного приёмочного прогона. Автоматический аналог — `npm run qa`: он сам готовит набор данных, запускает коллекции в порядке номеров и формирует отчёт newman.

1. Подготовьте окружение по `01_RUN_SYSTEM.md` и набор данных по разделу 4 (или `npm run qa`).
2. Запускайте коллекции **строго по возрастанию номера**: каждая следующая использует переменные предыдущей.
3. Отмечайте шаги в разделе 5: `[x]` — прошёл, `[ ]` — не выполнен или упал.
4. Заполните журнал ручного прогона (раздел 8): фактический код, статус, комментарий.
5. При падении заведите дефект по шаблону из раздела 9 со ссылкой на ID шага.
6. Сверьте результат с критериями приёмки (раздел 11).

| Что нужно | Команда |
|---|---|
| Полный цикл «как в CI» (стек + прогон) | `cd postman && npm run ci` |
| Полный автоматический прогон (стек уже поднят) | `cd postman && npm run qa -- --reset` |
| Только SQL-набор данных | `npm run qa:dataset` |
| Только коллекции (данные готовы) | `npm run qa:test` |
| Короткий smoke (00–02) | `npm run qa -- --only 00,01,02` |
| Порядок запуска коллекций | `npm run qa:list` |
| Перегенерировать этот файл | `npm run checklist` |

Подробности автоматизации — `postman/03_AUTOMATION.md`.

## 2. Легенда статусов

| Статус | Значение |
|---|---|
| `PASS` | Все проверки шага прошли |
| `FAIL` | Есть упавшая проверка или запрос |
| `BLOCKED` | Шаг нельзя выполнить из-за предусловия или предыдущего падения |
| `SKIP` | Шаг намеренно не выполнялся (фильтр, окружение, договорённость) |
| `НЕ ЗАПУЩЕН` | Шаг ещё не выполнялся |

## 3. Сводка по коллекциям

| № | Коллекция | Запросов | Проверок | Зависит от | Блокирующая |
|---:|---|---:|---:|---|---|
| 00 | Health check (Backend + Same Bank) | 2 | 2 | — | да |
| 01 | POST /v1/auth/login | 4 | 7 | — | да |
| 02 | GET /v1/auth/me | 4 | 5 | 01 | нет |
| 03 | GET /v1/categories | 4 | 6 | 01 | нет |
| 04 | POST /v1/goals | 4 | 5 | 01 | нет |
| 05 | GET /v1/goals | 4 | 9 | 01 | нет |
| 06 | GET /v1/goals/{goalId} | 4 | 5 | 01, 04 | нет |
| 07 | POST /v1/goals/{goalId}/contributions | 6 | 10 | 01, 04 | нет |
| 08 | POST /v1/sync/bank-connections/{connectionId} | 4 | 7 | 01 | нет |
| 09 | GET /v1/transactions | 4 | 7 | 01 | нет |
| 10 | GET /v1/transactions/{transactionId} | 4 | 5 | 01, 09 | нет |
| 11 | PUT /v1/transactions/{transactionId}/category | 4 | 5 | 01, 03, 09 | нет |
| 12 | POST /v1/budgets | 4 | 6 | 01, 03 | нет |
| 13 | GET /v1/budgets/{budgetId} | 4 | 5 | 01, 12 | нет |
| 14 | PUT /v1/budgets/{budgetId} | 4 | 5 | 01, 03, 12 | нет |
| 15 | GET Same Bank /v1/users/{externalUserId}/transactions | 4 | 6 | — | нет |
| 16 | POST Same Bank /test/users/{externalUserId}/transactions | 4 | 5 | — | нет |

«Зависит от» — коллекции, которые должны выполниться раньше, чтобы шаг получил нужные переменные окружения. Блокирующие коллекции (00, 01) останавливают прогон: без JWT остальные шаги бессмысленны.

## 4. Набор данных (SQL)

В ветке нет API создания категорий и банковского подключения, поэтому предусловия создаются напрямую в PostgreSQL. Скрипты лежат в `postman/sql/`, ручная инструкция — `02_TEST_DATA_SETUP.md`.

### 4.1. Чек-лист подготовки данных

| ID | Проверка | Ожидаемый результат | Блокирующая | Статус |
|---|---|---|---|---|
| SQL-01 | Flyway-миграции применены | Все миграции V1…V10 имеют success = true. | да |  |
| SQL-02 | Bootstrap-пользователь существует и ACTIVE | Ровно одна строка, account_status = ACTIVE. | да |  |
| SQL-03 | Две активные EXPENSE-категории | >= 2 активные пользовательские категории EXPENSE (QA Groceries, QA Transport). | да |  |
| SQL-04 | Активное подключение SAME_BANK | Одна ACTIVE-строка; её id автоматически попадает в Postman-переменную connectionId. | да |  |
| SQL-05 | Набор данных проходит проверку 01_verify_dataset.sql | Все строки checks = PASS, скрипт завершается с кодом 0. | да |  |
| SQL-06 | Сброс QA-данных перед повторным прогоном | Удалены только бюджеты и QA-цели указанного пользователя; транзакции и подключение сохранены. | нет (нужен для повторного прогона) |  |
| SQL-07 | Транзакции импортированы после синхронизации | После коллекции 08 — 120 импортированных demo-операций. | да (после 08) |  |

### 4.2. SQL и проверки

#### SQL-01 — Flyway-миграции применены

**Назначение:** Схема БД соответствует ветке (V1–V10), иначе API-тесты бессмысленны.

**SQL / команда:**

```sql
SELECT installed_rank, version, description, success
FROM flyway_schema_history
ORDER BY installed_rank;
```

**Ожидаемый результат:** Все миграции V1…V10 имеют success = true.

**Блокирующая:** да

#### SQL-02 — Bootstrap-пользователь существует и ACTIVE

**Назначение:** Postman логинится под APP_BOOTSTRAP_USER_EMAIL; без пользователя коллекция 01 упадёт.

**SQL / команда:**

```sql
SELECT id, email, account_status
FROM users
WHERE lower(email) = lower('admin@example.com');
```

**Ожидаемый результат:** Ровно одна строка, account_status = ACTIVE.

**Блокирующая:** да

#### SQL-03 — Две активные EXPENSE-категории

**Назначение:** POST /v1/categories отсутствует; категории нужны для бюджетов и PUT категории транзакции.

**SQL / команда:**

```sql
-- выполняется автоматически: postman/sql/00_prepare_dataset.sql
INSERT INTO categories (user_id, name, category_type, is_system, is_active)
SELECT u.id, 'QA Groceries', 'EXPENSE', FALSE, TRUE
FROM users u
WHERE lower(u.email) = lower('admin@example.com')
  AND NOT EXISTS (SELECT 1 FROM categories c
                  WHERE c.user_id = u.id
                    AND lower(c.name) = lower('QA Groceries'));
```

**Ожидаемый результат:** >= 2 активные пользовательские категории EXPENSE (QA Groceries, QA Transport).

**Блокирующая:** да

#### SQL-04 — Активное подключение SAME_BANK

**Назначение:** Синхронизация (коллекция 08) требует bank_connections с external_user_id = ext-user-1.

**SQL / команда:**

```sql
-- выполняется автоматически: postman/sql/00_prepare_dataset.sql
INSERT INTO bank_connections (user_id, provider_code, external_account_id,
                              external_user_id, connection_status)
SELECT u.id, 'SAME_BANK', 'ext-user-1', 'ext-user-1', 'ACTIVE'
FROM users u
WHERE lower(u.email) = lower('admin@example.com')
ON CONFLICT (user_id, provider_code, external_account_id)
DO UPDATE SET external_user_id = EXCLUDED.external_user_id,
              connection_status = 'ACTIVE',
              updated_at = CURRENT_TIMESTAMP;
```

**Ожидаемый результат:** Одна ACTIVE-строка; её id автоматически попадает в Postman-переменную connectionId.

**Блокирующая:** да

#### SQL-05 — Набор данных проходит проверку 01_verify_dataset.sql

**Назначение:** Единая проверка всех предусловий перед прогоном; падает с понятной ошибкой.

**SQL / команда:**

```sql
-- postman/sql/01_verify_dataset.sql
-- запускается оркестратором автоматически
```

**Ожидаемый результат:** Все строки checks = PASS, скрипт завершается с кодом 0.

**Блокирующая:** да

#### SQL-06 — Сброс QA-данных перед повторным прогоном

**Назначение:** Коллекция 07 завершает цель, 12 создаёт бюджет месяца — повтор без сброса даст 409.

**SQL / команда:**

```sql
-- postman/sql/02_reset_qa_data.sql (запускается с флагом --reset)
DELETE FROM budgets WHERE user_id = (SELECT id FROM users WHERE lower(email) = lower('admin@example.com'));
DELETE FROM savings_goals
 WHERE user_id = (SELECT id FROM users WHERE lower(email) = lower('admin@example.com'))
   AND name = 'QA накопительная цель';
```

**Ожидаемый результат:** Удалены только бюджеты и QA-цели указанного пользователя; транзакции и подключение сохранены.

**Блокирующая:** нет (нужен для повторного прогона)

#### SQL-07 — Транзакции импортированы после синхронизации

**Назначение:** Коллекции 09–11 требуют минимум одну транзакцию в текущем UTC-месяце.

**SQL / команда:**

```sql
SELECT count(*) AS qa_transactions
FROM transactions
WHERE user_id = (SELECT id FROM users WHERE lower(email) = lower('admin@example.com'))
  AND occurred_at >= date_trunc('month', CURRENT_TIMESTAMP AT TIME ZONE 'UTC') AT TIME ZONE 'UTC'
  AND occurred_at < (date_trunc('month', CURRENT_TIMESTAMP AT TIME ZONE 'UTC') + interval '1 month') AT TIME ZONE 'UTC';
```

**Ожидаемый результат:** После коллекции 08 — 120 импортированных demo-операций.

**Блокирующая:** да (после 08)

### 4.3. Параметры подготовки

| Параметр psql | Значение по умолчанию | Источник |
|---|---|---|
| `:qa_email` | `admin@example.com` | переменная Postman `login`, флаг `--login`, `QA_LOGIN` |
| `:external_user_id` | `ext-user-1` | флаг `--external-user-id`, `QA_EXTERNAL_USER_ID` |

Оркестратор выполняет `00_prepare_dataset.sql`, затем `01_verify_dataset.sql`, после чего сам читает `connectionId` из `bank_connections` и подставляет его в рабочее окружение прогона. Флаг `--reset` перед этим удаляет только QA-бюджеты и QA-цели пользователя.

> В этом прогоне SQL-набор выполнен автоматически (этапы 00 → 01); отдельные статусы в таблице не проставляются, потому что SQL-проверки не входят в `result.json` newman.

## 5. Чек-лист API по коллекциям

### 00 — Health check (Backend + Same Bank)

_Технический smoke-check доступности сервисов. Не входит в 16 прикладных API-маршрутов._

- [x] `PM-00-01` **01 — Backend health** — `GET /actuator/health` → 200 **(блокирующая)** — ✅ PASS
  - проверки: «Backend is healthy»
- [x] `PM-00-02` **02 — Same Bank health** — `GET /actuator/health` → 200 **(блокирующая)** — ✅ PASS
  - проверки: «Same Bank is healthy»

### 01 — POST /v1/auth/login

_Проверка логина: успешная выдача JWT, неверный пароль, обязательность login и нечувствительность email к регистру._

- [x] `PM-01-01` **01 — Успешный вход** — `POST /v1/auth/login` → 200 **(блокирующая)** — ✅ PASS
  - записывает в env: `token`
  - проверки: «HTTP 200»; «JWT response»; «No-store cache policy»
- [x] `PM-01-02` **02 — Неверный пароль** — `POST /v1/auth/login` → 401 — ✅ PASS
  - проверки: «HTTP 401»
- [x] `PM-01-03` **03 — Пустой login** — `POST /v1/auth/login` → 400 — ✅ PASS
  - проверки: «HTTP 400»
- [x] `PM-01-04` **04 — Login в верхнем регистре** — `POST /v1/auth/login` → 200 **(блокирующая)** — ✅ PASS
  - записывает в env: `token`
  - проверки: «HTTP 200»; «Case-insensitive login returns JWT»

### 02 — GET /v1/auth/me

_Проверка защищённого профиля и сценариев отказа при отсутствии или некорректном токене._

**Зависит от коллекций:** 01.

- [x] `PM-02-01` **01 — Текущий пользователь** — `GET /v1/auth/me` → 200 — ✅ PASS
  - зависит от: коллекции 01
  - записывает в env: `authenticatedUserId`
  - проверки: «HTTP 200»; «User identity present»
- [x] `PM-02-02` **02 — Без токена** — `GET /v1/auth/me` → 401 — ✅ PASS
  - проверки: «HTTP 401»
- [x] `PM-02-03` **03 — Поддельный JWT** — `GET /v1/auth/me` → 401 — ✅ PASS
  - проверки: «HTTP 401»
- [x] `PM-02-04` **04 — Basic вместо Bearer** — `GET /v1/auth/me` → 401 — ✅ PASS
  - проверки: «HTTP 401»

### 03 — GET /v1/categories

_Проверка доступных категорий, их структуры и авторизации. Эта коллекция сохраняет firstCategoryId и secondCategoryId для бюджетов и назначения категории транзакции. В текущей ветке нет POST /v1/categories. Для тестов бюджетов и ручной классификации подготовьте минимум две категории в БД по SQL из postman/02_TEST_DATA_SETUP.md._

**Зависит от коллекций:** 01.

- [x] `PM-03-01` **01 — Список категорий** — `GET /v1/categories` → 200 — ✅ PASS
  - зависит от: коллекции 01
  - записывает в env: `firstCategoryId`, `secondCategoryId`, `categoryId`
  - проверки: «HTTP 200»; «Category list contract»
- [x] `PM-03-02` **02 — Без токена** — `GET /v1/categories` → 401 — ✅ PASS
  - проверки: «HTTP 401»
- [x] `PM-03-03` **03 — Некорректный JWT** — `GET /v1/categories` → 401 — ✅ PASS
  - проверки: «HTTP 401»
- [x] `PM-03-04` **04 — Bearer в нижнем регистре** — `GET /v1/categories` → 200 — ✅ PASS
  - зависит от: коллекции 01
  - проверки: «HTTP 200»; «Result remains JSON array»

### 04 — POST /v1/goals

_Создание цели и проверки валидности полей. Положительный запрос первым сохраняет goalId в окружение._

**Зависит от коллекций:** 01.

- [x] `PM-04-01` **01 — Создать цель** — `POST /v1/goals` → 201 — ✅ PASS
  - зависит от: коллекции 01
  - записывает в env: `goalId`
  - проверки: «HTTP 201 Created»; «Goal response has required fields»
- [x] `PM-04-02` **02 — Нулевая сумма** — `POST /v1/goals` → 400 — ✅ PASS
  - зависит от: коллекции 01
  - проверки: «HTTP 400»
- [x] `PM-04-03` **03 — Некорректная валюта** — `POST /v1/goals` → 400 — ✅ PASS
  - зависит от: коллекции 01
  - проверки: «HTTP 400»
- [x] `PM-04-04` **04 — Прошедшая targetDate** — `POST /v1/goals` → 400 — ✅ PASS
  - зависит от: коллекции 01
  - проверки: «HTTP 400»

### 05 — GET /v1/goals

_Проверка списка целей, фильтра статуса и валидации курсора. Текущий контракт: неизвестное значение status не валидируется — фильтр просто не находит совпадений и возвращает пустую страницу (200). Если в API появится валидация статуса, вернуть ожидание 400._

**Зависит от коллекций:** 01.

- [x] `PM-05-01` **01 — Список целей** — `GET /v1/goals?limit=50` → 200 — ✅ PASS
  - зависит от: коллекции 01
  - проверки: «HTTP 200»; «Goal page shape»; «Progress fields»
- [x] `PM-05-02` **02 — Фильтр активных целей** — `GET /v1/goals?status=ACTIVE&limit=50` → 200 — ✅ PASS
  - зависит от: коллекции 01
  - проверки: «HTTP 200»; «Every item is ACTIVE»
- [x] `PM-05-03` **03 — Неизвестный статус (пустая страница)** — `GET /v1/goals?status=UNKNOWN` → 200 — ✅ PASS
  - зависит от: коллекции 01
  - проверки: «HTTP 200»; «Unknown status returns empty page»; «Cursor is empty»
- [x] `PM-05-04` **04 — Некорректный cursor** — `GET /v1/goals?cursor=not-a-valid-cursor` → 400 — ✅ PASS
  - зависит от: коллекции 01
  - проверки: «HTTP 400»

### 06 — GET /v1/goals/{goalId}

_Проверка чтения цели, отсутствующего ресурса, формата UUID и защиты JWT._

**Зависит от коллекций:** 01, 04.

- [x] `PM-06-01` **01 — Получить созданную цель** — `GET /v1/goals/{{goalId}}` → 200 — ✅ PASS
  - зависит от: коллекции 01, 04
  - проверки: «HTTP 200»; «Requested goal returned»
- [x] `PM-06-02` **02 — Несуществующая цель** — `GET /v1/goals/00000000-0000-4000-8000-000000000001` → 404 — ✅ PASS
  - зависит от: коллекции 01
  - проверки: «HTTP 404»
- [x] `PM-06-03` **03 — Некорректный UUID** — `GET /v1/goals/not-a-uuid` → 400 — ✅ PASS
  - зависит от: коллекции 01
  - проверки: «HTTP 400»
- [x] `PM-06-04` **04 — Без токена** — `GET /v1/goals/{{goalId}}` → 401 — ✅ PASS
  - зависит от: коллекции 04
  - проверки: «HTTP 401»

### 07 — POST /v1/goals/{goalId}/contributions

_Последовательный сценарий накопления: взнос, идемпотентный повтор, валидация суммы, запрет перебора остатка, достижение цели и запрет пополнения завершённой цели. Перед запуском сначала выполните коллекцию 04 — POST /v1/goals, чтобы получить свежий goalId. Текущий контракт: заголовок Idempotency-Key обязателен для каждого запроса (повтор с тем же ключом и тем же телом возвращает сохранённый ответ и 200); сумма взноса не может превышать остаток до цели (422), ровно остаток — завершает цель; пополнение завершённой цели — 409. Важно: запрос «Довести цель до выполнения» завершает цель. Для повторного прогона сначала повторно выполните коллекцию создания цели и получите новый goalId._

**Зависит от коллекций:** 01, 04.

- [x] `PM-07-01` **01 — Малое пополнение** — `POST /v1/goals/{{goalId}}/contributions` → 201 — ✅ PASS
  - предусловия: Свежий goalId: перед повтором выполнить коллекцию 04
  - зависит от: коллекции 01, 04
  - записывает в env: `contributionKey`, `contributionId`, `remainingAmount`, `overRemainingAmount`
  - проверки: «HTTP 201»; «Contribution and updated goal returned»
- [x] `PM-07-02` **02 — Повтор с тем же Idempotency-Key** — `POST /v1/goals/{{goalId}}/contributions` → 200 — ✅ PASS
  - предусловия: Свежий goalId: перед повтором выполнить коллекцию 04
  - зависит от: коллекции 01, 04
  - внутри коллекции: сначала 1. 01 — Малое пополнение
  - проверки: «HTTP 200 на повтор»; «Replay returns the same contribution»
- [x] `PM-07-03` **03 — Некорректная сумма** — `POST /v1/goals/{{goalId}}/contributions` → 400 — ✅ PASS
  - предусловия: Свежий goalId: перед повтором выполнить коллекцию 04
  - зависит от: коллекции 01, 04
  - проверки: «HTTP 400»
- [x] `PM-07-04` **04 — Пополнение больше остатка** — `POST /v1/goals/{{goalId}}/contributions` → 422 — ✅ PASS
  - предусловия: Свежий goalId: перед повтором выполнить коллекцию 04
  - зависит от: коллекции 01, 04
  - внутри коллекции: сначала 1. 01 — Малое пополнение
  - проверки: «HTTP 422»; «Goal is not completed by oversized contribution»
- [x] `PM-07-05` **05 — Довести цель до выполнения** — `POST /v1/goals/{{goalId}}/contributions` → 201 — ✅ PASS
  - предусловия: Свежий goalId: перед повтором выполнить коллекцию 04
  - зависит от: коллекции 01, 04
  - внутри коллекции: сначала 1. 01 — Малое пополнение
  - проверки: «HTTP 201»; «Goal completed when target reached»
- [x] `PM-07-06` **06 — Пополнение завершённой цели** — `POST /v1/goals/{{goalId}}/contributions` → 409 — ✅ PASS
  - предусловия: Свежий goalId: перед повтором выполнить коллекцию 04
  - зависит от: коллекции 01, 04
  - проверки: «HTTP 409»

### 08 — POST /v1/sync/bank-connections/{connectionId}

_Интеграционный сценарий backend ↔ Same Bank: успешный импорт, формат месяца, несуществующее подключение и повторный импорт. Сценарий 409 при параллельном запуске не включён в последовательный набор, так как требует одновременных запросов. Требуется активная строка bank_connections с external_account_id=ext-user-1 и external_user_id=ext-user-1. Same Bank должен быть доступен и использовать тот же SAME_BANK_SERVICE_TOKEN, что и backend._

**Зависит от коллекций:** 01.

- [x] `PM-08-01` **01 — Запустить синхронизацию** — `POST /v1/sync/bank-connections/{{connectionId}}?month={{month}}` → 200 — ✅ PASS
  - предусловия: Сначала выполните SQL-подготовку bank_connections из postman/02_TEST_DATA_SETUP.md и задайте connectionId.; SQL-набор данных: активная запись bank_connections (connectionId)
  - зависит от: коллекции 01
  - записывает в env: `month`, `syncRunId`
  - проверки: «HTTP 200»; «Sync successful»
- [x] `PM-08-02` **02 — Неверный формат месяца** — `POST /v1/sync/bank-connections/{{connectionId}}?month=2026-99` → 400 — ✅ PASS
  - предусловия: SQL-набор данных: активная запись bank_connections (connectionId)
  - зависит от: коллекции 01
  - проверки: «HTTP 400»
- [x] `PM-08-03` **03 — Подключение не найдено** — `POST /v1/sync/bank-connections/00000000-0000-4000-8000-000000000005?month={{month}}` → 404 — ✅ PASS
  - предусловия: Сначала выполните SQL-подготовку bank_connections из postman/02_TEST_DATA_SETUP.md и задайте connectionId.; SQL-набор данных: активная запись bank_connections (connectionId)
  - зависит от: коллекции 01
  - записывает в env: `month`
  - проверки: «HTTP 404»
- [x] `PM-08-04` **04 — Повторная синхронизация** — `POST /v1/sync/bank-connections/{{connectionId}}?month={{month}}` → 200 — ✅ PASS
  - предусловия: Сначала выполните SQL-подготовку bank_connections из postman/02_TEST_DATA_SETUP.md и задайте connectionId.; SQL-набор данных: активная запись bank_connections (connectionId)
  - зависит от: коллекции 01
  - внутри коллекции: сначала 1. 01 — Запустить синхронизацию
  - записывает в env: `month`
  - проверки: «HTTP 200 after completed run»; «A new completed run is returned»; «Seed records are deduplicated»

### 09 — GET /v1/transactions

_Проверка выдачи транзакций за месяц, фильтра типа и валидации параметров. Для тестовой выборки сначала выполните синхронизацию Same Bank._

**Зависит от коллекций:** 01.

- [x] `PM-09-01` **01 — Транзакции за месяц** — `GET /v1/transactions?month={{month}}&limit=10` → 200 — ✅ PASS
  - зависит от: коллекции 01
  - записывает в env: `month`, `transactionId`, `transactionVersion`, `transactionCategoryId`
  - проверки: «HTTP 200»; «Transaction page shape»; «Seed transaction available»
- [x] `PM-09-02` **02 — Только расходы** — `GET /v1/transactions?month={{month}}&limit=50&type=EXPENSE` → 200 — ✅ PASS
  - зависит от: коллекции 01
  - записывает в env: `month`
  - проверки: «HTTP 200»; «All rows are expenses»
- [x] `PM-09-03` **03 — Неизвестный тип** — `GET /v1/transactions?month={{month}}&type=REFUND` → 400 — ✅ PASS
  - зависит от: коллекции 01
  - записывает в env: `month`
  - проверки: «HTTP 400»
- [x] `PM-09-04` **04 — Некорректный cursor** — `GET /v1/transactions?month={{month}}&cursor=bad-cursor` → 400 — ✅ PASS
  - зависит от: коллекции 01
  - записывает в env: `month`
  - проверки: «HTTP 400»

### 10 — GET /v1/transactions/{transactionId}

_Проверка чтения транзакции и ответов для отсутствующего ресурса, некорректного UUID и неавторизованного запроса. Перед запуском выполните коллекцию 09 — GET /v1/transactions, чтобы заполнить transactionId. Транзакции должны быть предварительно импортированы через endpoint синхронизации._

**Зависит от коллекций:** 01, 09.

- [x] `PM-10-01` **01 — Получить транзакцию** — `GET /v1/transactions/{{transactionId}}` → 200 — ✅ PASS
  - зависит от: коллекции 01, 09
  - записывает в env: `transactionVersion`, `transactionCategoryId`
  - проверки: «HTTP 200»; «Transaction shape»
- [x] `PM-10-02` **02 — Несуществующий UUID** — `GET /v1/transactions/00000000-0000-4000-8000-000000000002` → 404 — ✅ PASS
  - зависит от: коллекции 01
  - проверки: «HTTP 404»
- [x] `PM-10-03` **03 — Некорректный UUID** — `GET /v1/transactions/not-a-uuid` → 400 — ✅ PASS
  - зависит от: коллекции 01
  - проверки: «HTTP 400»
- [x] `PM-10-04` **04 — Без токена** — `GET /v1/transactions/{{transactionId}}` → 401 — ✅ PASS
  - зависит от: коллекции 09
  - проверки: «HTTP 401»

### 11 — PUT /v1/transactions/{transactionId}/category

_Проверка смены категории и защиты от конкурентного обновления по version. Контракт запроса: {categoryId, version} (без reason). Контракт ответа: {transaction, affectedCategories}, где transaction — операция с вложенной категорией (transaction.category.id) и новой версией. Зависимости: перед запуском выполнить GET /v1/categories и GET /v1/transactions/{transactionId}. Для корректного позитивного изменения нужно не менее двух активных EXPENSE-категорий и актуальная transactionVersion. Запрос 02 использует исходную версию, сохранённую до запроса 01._

**Зависит от коллекций:** 01, 03, 09.

- [x] `PM-11-01` **01 — Изменить категорию** — `PUT /v1/transactions/{{transactionId}}/category` → 200 — ✅ PASS
  - предусловия: Перед запуском выполните GET /v1/categories и создайте минимум две активные EXPENSE-категории в БД.; Не менее двух активных EXPENSE-категорий (SQL 00_prepare_dataset.sql)
  - зависит от: коллекции 01, 03, 09
  - записывает в env: `categoryId`, `transactionVersionBeforeChange`, `transactionVersion`, `transactionCategoryId`
  - проверки: «HTTP 200»; «Category assigned and version advanced»
- [x] `PM-11-02` **02 — Старая версия** — `PUT /v1/transactions/{{transactionId}}/category` → 409 — ✅ PASS
  - предусловия: Не менее двух активных EXPENSE-категорий (SQL 00_prepare_dataset.sql)
  - зависит от: коллекции 01, 03, 09
  - внутри коллекции: сначала 1. 01 — Изменить категорию
  - проверки: «HTTP 409»
- [x] `PM-11-03` **03 — Отрицательная версия** — `PUT /v1/transactions/{{transactionId}}/category` → 400 — ✅ PASS
  - предусловия: Не менее двух активных EXPENSE-категорий (SQL 00_prepare_dataset.sql)
  - зависит от: коллекции 01, 03, 09
  - проверки: «HTTP 400»
- [x] `PM-11-04` **04 — Транзакция не найдена** — `PUT /v1/transactions/00000000-0000-4000-8000-000000000003/category` → 404 — ✅ PASS
  - предусловия: Не менее двух активных EXPENSE-категорий (SQL 00_prepare_dataset.sql)
  - зависит от: коллекции 01, 03
  - проверки: «HTTP 404»

### 12 — POST /v1/budgets

_Проверка создания бюджета, идемпотентного повтора, конфликта ключа и обязательности заголовка. Перед первым прогоном удалите предыдущий QA-бюджет текущего месяца по SQL в postman/02_TEST_DATA_SETUP.md. Шаги 01–03 используют один и тот же Idempotency-Key внутри текущего прогона; перед следующим запуском request 01 генерирует новый GUID._

**Зависит от коллекций:** 01, 03.

- [x] `PM-12-01` **01 — Создать бюджет** — `POST /v1/budgets` → 201 — ✅ PASS
  - предусловия: Сначала выполните GET /v1/categories и подготовьте активную EXPENSE-категорию.; Не менее двух активных EXPENSE-категорий (SQL 00_prepare_dataset.sql); Бюджет текущего месяца ещё не создан (иначе 02_reset_qa_data.sql)
  - зависит от: коллекции 01, 03
  - записывает в env: `budgetMonth`, `createBudgetIdempotencyKey`, `budgetId`, `budgetVersion`
  - проверки: «HTTP 201»; «Budget created»
- [x] `PM-12-02` **02 — Идемпотентный повтор** — `POST /v1/budgets` → 201 — ✅ PASS
  - предусловия: Не менее двух активных EXPENSE-категорий (SQL 00_prepare_dataset.sql); Бюджет текущего месяца ещё не создан (иначе 02_reset_qa_data.sql)
  - зависит от: коллекции 01, 03
  - внутри коллекции: сначала 1. 01 — Создать бюджет
  - проверки: «Same idempotent request replays 201»; «No duplicate budget»
- [x] `PM-12-03` **03 — Ключ с изменённым payload** — `POST /v1/budgets` → 409 — ✅ PASS
  - предусловия: Не менее двух активных EXPENSE-категорий (SQL 00_prepare_dataset.sql); Бюджет текущего месяца ещё не создан (иначе 02_reset_qa_data.sql)
  - зависит от: коллекции 01, 03
  - внутри коллекции: сначала 1. 01 — Создать бюджет
  - проверки: «HTTP 409»
- [x] `PM-12-04` **04 — Без Idempotency-Key** — `POST /v1/budgets` → 400 — ✅ PASS
  - предусловия: Не менее двух активных EXPENSE-категорий (SQL 00_prepare_dataset.sql); Бюджет текущего месяца ещё не создан (иначе 02_reset_qa_data.sql)
  - зависит от: коллекции 01, 03
  - внутри коллекции: сначала 1. 01 — Создать бюджет
  - проверки: «HTTP 400»

### 13 — GET /v1/budgets/{budgetId}

_Проверка чтения бюджета, отсутствующего ресурса, UUID и авторизации. Сначала выполните коллекцию 12 — POST /v1/budgets, чтобы получить budgetId._

**Зависит от коллекций:** 01, 12.

- [x] `PM-13-01` **01 — Получить бюджет** — `GET /v1/budgets/{{budgetId}}` → 200 — ✅ PASS
  - зависит от: коллекции 01, 12
  - записывает в env: `budgetVersion`
  - проверки: «HTTP 200»; «Budget details»
- [x] `PM-13-02` **02 — Бюджет не найден** — `GET /v1/budgets/00000000-0000-4000-8000-000000000004` → 404 — ✅ PASS
  - зависит от: коллекции 01
  - проверки: «HTTP 404»
- [x] `PM-13-03` **03 — Некорректный UUID** — `GET /v1/budgets/not-a-uuid` → 400 — ✅ PASS
  - зависит от: коллекции 01
  - проверки: «HTTP 400»
- [x] `PM-13-04` **04 — Без токена** — `GET /v1/budgets/{{budgetId}}` → 401 — ✅ PASS
  - зависит от: коллекции 12
  - проверки: «HTTP 401»

### 14 — PUT /v1/budgets/{budgetId}

_Проверка успешного изменения бюджета, контроля версии и ошибок распределения долей. Предварительно выполнить 12 — POST /v1/budgets. PUT допускается только для бюджета текущего месяца в зоне app.time-zone (по умолчанию UTC). Запрос 02 намеренно повторяет старую версию после успешного запроса 01._

**Зависит от коллекций:** 01, 03, 12.

- [x] `PM-14-01` **01 — Обновить бюджет** — `PUT /v1/budgets/{{budgetId}}` → 200 — ✅ PASS
  - предусловия: Не задана budgetVersion. Выполните создание/получение бюджета.; Бюджет текущего месяца ещё не создан (иначе 02_reset_qa_data.sql)
  - зависит от: коллекции 01, 03, 12
  - записывает в env: `budgetVersionBeforeUpdate`, `budgetVersion`
  - проверки: «HTTP 200»; «Version advanced»
- [x] `PM-14-02` **02 — Конфликт версии** — `PUT /v1/budgets/{{budgetId}}` → 409 — ✅ PASS
  - предусловия: Бюджет текущего месяца ещё не создан (иначе 02_reset_qa_data.sql)
  - зависит от: коллекции 01, 03, 12
  - внутри коллекции: сначала 1. 01 — Обновить бюджет
  - проверки: «HTTP 409»
- [x] `PM-14-03` **03 — Некорректная сумма allocations** — `PUT /v1/budgets/{{budgetId}}` → 422 — ✅ PASS
  - предусловия: Бюджет текущего месяца ещё не создан (иначе 02_reset_qa_data.sql)
  - зависит от: коллекции 01, 03, 12
  - внутри коллекции: сначала 1. 01 — Обновить бюджет
  - проверки: «HTTP 422»
- [x] `PM-14-04` **04 — Нулевая версия** — `PUT /v1/budgets/{{budgetId}}` → 400 — ✅ PASS
  - предусловия: Бюджет текущего месяца ещё не создан (иначе 02_reset_qa_data.sql)
  - зависит от: коллекции 01, 03, 12
  - проверки: «HTTP 400»

### 15 — GET Same Bank /v1/users/{externalUserId}/transactions

_Проверка защищённой выдачи транзакций Same Bank, пагинации по cursor, формата месяца и service token. Same Bank поднимает демо-пользователя ext-user-1 и 120 текущих записей при старте сервиса. В Postman Environment externalUserId должен быть ext-user-1._

- [x] `PM-15-01` **01 — Первая страница** — `GET /v1/users/{{externalUserId}}/transactions?month={{month}}&limit=10` → 200 — ✅ PASS
  - записывает в env: `month`, `sameBankCursor`, `sameBankFirstIds`
  - проверки: «HTTP 200»; «First page and cursor»
- [x] `PM-15-02` **02 — Следующая страница** — `GET /v1/users/{{externalUserId}}/transactions?month={{month}}&limit=10&cursor={{sameBankCursor}}` → 200 — ✅ PASS
  - внутри коллекции: сначала 1. 01 — Первая страница
  - записывает в env: `month`
  - проверки: «HTTP 200»; «Cursor moves to another page»
- [x] `PM-15-03` **03 — Некорректный month** — `GET /v1/users/{{externalUserId}}/transactions?month=2026-99` → 400 — ✅ PASS
  - проверки: «HTTP 400»
- [x] `PM-15-04` **04 — Без service token** — `GET /v1/users/{{externalUserId}}/transactions?month={{month}}` → 401 — ✅ PASS
  - записывает в env: `month`
  - проверки: «HTTP 401»

### 16 — POST Same Bank /test/users/{externalUserId}/transactions

_Проверка тестового upsert-эндпоинта Same Bank: создание, повторная отправка, обновление по тому же id и обязательность service token. Контроллер не содержит прикладной валидации BankTransaction; HTTP 200 не доказывает сохранение всех полей. Проверяйте фактическое состояние через коллекцию 15 — GET Same Bank transactions. POST возвращает void без представления созданного объекта._

- [x] `PM-16-01` **01 — Добавить операцию** — `POST /test/users/{{externalUserId}}/transactions` → 200 — ✅ PASS
  - записывает в env: `month`, `bankOperationAt`
  - проверки: «HTTP 200»
- [x] `PM-16-02` **02 — Повторная отправка того же payload** — `POST /test/users/{{externalUserId}}/transactions` → 200 — ✅ PASS
  - внутри коллекции: сначала 1. 01 — Добавить операцию
  - проверки: «HTTP 200»
- [x] `PM-16-03` **03 — Upsert с тем же id и другой суммой** — `POST /test/users/{{externalUserId}}/transactions` → 200 — ✅ PASS
  - внутри коллекции: сначала 1. 01 — Добавить операцию
  - проверки: «HTTP 200»; «Updated upsert is visible in GET result»
- [x] `PM-16-04` **04 — Без service token** — `POST /test/users/{{externalUserId}}/transactions` → 401 — ✅ PASS
  - записывает в env: `month`, `bankOperationAt`
  - проверки: «HTTP 401»

## 6. Пайплайн CI

Workflow `.github/workflows/postman-newman.yml` запускается на каждый `push` и `pull_request` (и вручную через `workflow_dispatch`).

| Этап | Проверка | Ожидание | Артефакт | Статус |
|---|---|---|---|---|
| Триггер | Workflow .github/workflows/postman-newman.yml запускается на каждый push и pull_request | В Actions появляется запуск «Postman E2E (newman)» | — |  |
| Зависимости | Node.js 22 + `npm ci` в каталоге postman, newman установлен | Шаг завершён, newman доступен оркестратору | — |  |
| Проверка скриптов | `npm run check:collections` — синтаксис test/prerequest-скриптов и отсутствие зарезервированных имён песочницы (`data`, `request`, `response`…) | Проблем нет; иначе пайплайн падает до сборки стека | — |  |
| .env | Скопирован .env.example, сгенерирован JWT_SECRET_BASE64 (>= 32 байта); POSTGRES_*, APP_BOOTSTRAP_*, SPRING_PROFILES_ACTIVE=local, SAME_BANK_SERVICE_TOKEN — из примера | docker compose config проходит без ошибок интерполяции | — |  |
| Стек | `docker compose up -d --wait postgres same-bank backend` | postgres/same-bank/backend в состоянии healthy, порты 8080/8081 отвечают | логи контейнеров при падении |  |
| SQL-набор | Оркестратор выполняет 00_prepare_dataset.sql и 01_verify_dataset.sql, забирает connectionId | SQL завершён, connectionId подставлен в Postman Environment | stdout SQL в логе шага |  |
| Прогон | Коллекции запускаются строго по возрастанию числового префикса (00 → 16), состояние передаётся через exported environment | Все 17 коллекций отработали; token/goalId/budgetId доступны следующим шагам | raw/*.json, junit/*.xml |  |
| Отчёт | Сгенерированы report.html, junit.xml, summary.md, result.json | Отчёт открывается локально, JUnit валиден, сводка добавлена в GitHub Step Summary | postman-newman-report (14 дней) |  |
| Очистка | `docker compose down -v` выполняется всегда | Контейнеры и volume удалены, раннер чистый | — |  |

> Прогон `run-2026-12-13_08-38-10` выполнен локально (`npm run qa`), а не через GitHub Actions, поэтому статусы CI-этапов не заполняются.

## 7. Переменные Postman Environment

Переменные задаются в `FinanceApp_Local.postman_environment.json`; при автоматическом прогоне подставляются в рабочую копию окружения. Вручную заполнять нужно только те, что помечены «да».

| Переменная | По умолчанию | Чем заполняется | Примечание | Ручной ввод |
|---|---|---|---|---|
| `baseUrl` | http://localhost:8080 | CI / --base-url | Базовый URL backend | нет |
| `sameBankBaseUrl` | http://localhost:8081 | CI / --same-bank-url | Базовый URL эмулятора Same Bank | нет |
| `login` | admin@example.com | CI / .env (APP_BOOTSTRAP_USER_EMAIL) | Email QA-пользователя | нет |
| `loginUpper` | ADMIN@EXAMPLE.COM | статическое значение | Тот же email в верхнем регистре для теста регистронезависимости | нет |
| `password` | AdminPassword123! | CI / .env (APP_BOOTSTRAP_USER_PASSWORD) | Пароль bootstrap-пользователя | нет |
| `token` | (пусто) | коллекция 01 | JWT, выдаётся при логине | да |
| `authenticatedUserId` | (пусто) | коллекция 02 | id текущего пользователя | да |
| `goalId` | (пусто) | коллекция 04 | id созданной цели | да |
| `contributionId` | (пусто) | коллекция 07 | id взноса | да |
| `month` | (пусто) | pre-request коллекций 08/09/15/16 | Текущий UTC-месяц YYYY-MM | да |
| `transactionId` | (пусто) | коллекция 09 | Первая транзакция из списка | да |
| `transactionVersion` | (пусто) | коллекции 09/10/11 | Версия транзакции для optimistic locking | да |
| `transactionVersionBeforeChange` | (пусто) | коллекция 11 | Версия до изменения — для проверки 409 | да |
| `transactionCategoryId` | (пусто) | коллекции 09/10/11 | Текущая категория транзакции | да |
| `firstCategoryId` | (пусто) | коллекция 03 | Первая EXPENSE-категория | да |
| `secondCategoryId` | (пусто) | коллекция 03 | Вторая EXPENSE-категория | да |
| `categoryId` | (пусто) | коллекция 11 | Категория, назначаемая транзакции/бюджету | да |
| `otherCategoryId` | (пусто) | не используется | Резерв | да |
| `budgetMonth` | (пусто) | пре-request коллекции 12 | Текущий UTC-месяц бюджета | да |
| `createBudgetIdempotencyKey` | (пусто) | пре-request коллекции 12 | GUID для Idempotency-Key | да |
| `budgetId` | (пусто) | коллекция 12 | id созданного бюджета | да |
| `budgetVersion` | (пусто) | коллекции 12/13/14 | Версия бюджета | да |
| `budgetVersionBeforeUpdate` | (пусто) | коллекция 14 | Версия до PUT — для проверки 409 | да |
| `connectionId` | PASTE_UUID_FROM_SQL | SQL 00_prepare_dataset.sql | id активного подключения SAME_BANK | да |
| `externalUserId` | ext-user-1 | CI / --external-user-id | Внешний пользователь Same Bank (ext-user-1) | нет |
| `sameBankToken` | dev-same-bank-token-123 | CI / .env (SAME_BANK_SERVICE_TOKEN) | X-Service-Token для Same Bank | нет |
| `sameBankCursor` | (пусто) | коллекция 15 | nextCursor первой страницы | да |
| `sameBankFirstIds` | (пусто) | коллекция 15 | id первой страницы — для проверки пагинации | да |
| `syncRunId` | (пусто) | коллекция 08 | id запуска синхронизации | да |
| `bankOperationAt` | (пусто) | пре-request коллекции 16 | occurredAt тестовой операции | да |

## 8. Журнал ручного прогона

Заполнено автоматически из прогона `run-2026-12-13_08-38-10`. Для ручной приёмки можно править статусы и комментарии; повторная генерация с `--results` перезапишет таблицу.

| ID | Шаг | Ожидаемый код | Факт. код | Статус | Комментарий / дефект |
|---|---|---|---|---|---|
| PM-00-01 | 01 — Backend health | 200 | 200 | PASS |  |
| PM-00-02 | 02 — Same Bank health | 200 | 200 | PASS |  |
| PM-01-01 | 01 — Успешный вход | 200 | 200 | PASS |  |
| PM-01-02 | 02 — Неверный пароль | 401 | 401 | PASS |  |
| PM-01-03 | 03 — Пустой login | 400 | 400 | PASS |  |
| PM-01-04 | 04 — Login в верхнем регистре | 200 | 200 | PASS |  |
| PM-02-01 | 01 — Текущий пользователь | 200 | 200 | PASS |  |
| PM-02-02 | 02 — Без токена | 401 | 401 | PASS |  |
| PM-02-03 | 03 — Поддельный JWT | 401 | 401 | PASS |  |
| PM-02-04 | 04 — Basic вместо Bearer | 401 | 401 | PASS |  |
| PM-03-01 | 01 — Список категорий | 200 | 200 | PASS |  |
| PM-03-02 | 02 — Без токена | 401 | 401 | PASS |  |
| PM-03-03 | 03 — Некорректный JWT | 401 | 401 | PASS |  |
| PM-03-04 | 04 — Bearer в нижнем регистре | 200 | 200 | PASS |  |
| PM-04-01 | 01 — Создать цель | 201 | 201 | PASS |  |
| PM-04-02 | 02 — Нулевая сумма | 400 | 400 | PASS |  |
| PM-04-03 | 03 — Некорректная валюта | 400 | 400 | PASS |  |
| PM-04-04 | 04 — Прошедшая targetDate | 400 | 400 | PASS |  |
| PM-05-01 | 01 — Список целей | 200 | 200 | PASS |  |
| PM-05-02 | 02 — Фильтр активных целей | 200 | 200 | PASS |  |
| PM-05-03 | 03 — Неизвестный статус (пустая страница) | 200 | 200 | PASS |  |
| PM-05-04 | 04 — Некорректный cursor | 400 | 400 | PASS |  |
| PM-06-01 | 01 — Получить созданную цель | 200 | 200 | PASS |  |
| PM-06-02 | 02 — Несуществующая цель | 404 | 404 | PASS |  |
| PM-06-03 | 03 — Некорректный UUID | 400 | 400 | PASS |  |
| PM-06-04 | 04 — Без токена | 401 | 401 | PASS |  |
| PM-07-01 | 01 — Малое пополнение | 201 | 201 | PASS |  |
| PM-07-02 | 02 — Повтор с тем же Idempotency-Key | 200 | 200 | PASS |  |
| PM-07-03 | 03 — Некорректная сумма | 400 | 400 | PASS |  |
| PM-07-04 | 04 — Пополнение больше остатка | 422 | 422 | PASS |  |
| PM-07-05 | 05 — Довести цель до выполнения | 201 | 201 | PASS |  |
| PM-07-06 | 06 — Пополнение завершённой цели | 409 | 409 | PASS |  |
| PM-08-01 | 01 — Запустить синхронизацию | 200 | 200 | PASS |  |
| PM-08-02 | 02 — Неверный формат месяца | 400 | 400 | PASS |  |
| PM-08-03 | 03 — Подключение не найдено | 404 | 404 | PASS |  |
| PM-08-04 | 04 — Повторная синхронизация | 200 | 200 | PASS |  |
| PM-09-01 | 01 — Транзакции за месяц | 200 | 200 | PASS |  |
| PM-09-02 | 02 — Только расходы | 200 | 200 | PASS |  |
| PM-09-03 | 03 — Неизвестный тип | 400 | 400 | PASS |  |
| PM-09-04 | 04 — Некорректный cursor | 400 | 400 | PASS |  |
| PM-10-01 | 01 — Получить транзакцию | 200 | 200 | PASS |  |
| PM-10-02 | 02 — Несуществующий UUID | 404 | 404 | PASS |  |
| PM-10-03 | 03 — Некорректный UUID | 400 | 400 | PASS |  |
| PM-10-04 | 04 — Без токена | 401 | 401 | PASS |  |
| PM-11-01 | 01 — Изменить категорию | 200 | 200 | PASS |  |
| PM-11-02 | 02 — Старая версия | 409 | 409 | PASS |  |
| PM-11-03 | 03 — Отрицательная версия | 400 | 400 | PASS |  |
| PM-11-04 | 04 — Транзакция не найдена | 404 | 404 | PASS |  |
| PM-12-01 | 01 — Создать бюджет | 201 | 201 | PASS |  |
| PM-12-02 | 02 — Идемпотентный повтор | 201 | 201 | PASS |  |
| PM-12-03 | 03 — Ключ с изменённым payload | 409 | 409 | PASS |  |
| PM-12-04 | 04 — Без Idempotency-Key | 400 | 400 | PASS |  |
| PM-13-01 | 01 — Получить бюджет | 200 | 200 | PASS |  |
| PM-13-02 | 02 — Бюджет не найден | 404 | 404 | PASS |  |
| PM-13-03 | 03 — Некорректный UUID | 400 | 400 | PASS |  |
| PM-13-04 | 04 — Без токена | 401 | 401 | PASS |  |
| PM-14-01 | 01 — Обновить бюджет | 200 | 200 | PASS |  |
| PM-14-02 | 02 — Конфликт версии | 409 | 409 | PASS |  |
| PM-14-03 | 03 — Некорректная сумма allocations | 422 | 422 | PASS |  |
| PM-14-04 | 04 — Нулевая версия | 400 | 400 | PASS |  |
| PM-15-01 | 01 — Первая страница | 200 | 200 | PASS |  |
| PM-15-02 | 02 — Следующая страница | 200 | 200 | PASS |  |
| PM-15-03 | 03 — Некорректный month | 400 | 400 | PASS |  |
| PM-15-04 | 04 — Без service token | 401 | 401 | PASS |  |
| PM-16-01 | 01 — Добавить операцию | 200 | 200 | PASS |  |
| PM-16-02 | 02 — Повторная отправка того же payload | 200 | 200 | PASS |  |
| PM-16-03 | 03 — Upsert с тем же id и другой суммой | 200 | 200 | PASS |  |
| PM-16-04 | 04 — Без service token | 401 | 401 | PASS |  |

## 9. Журнал дефектов (шаблон)

| ID | ID шага | Коллекция | Запрос | Факт. код | Ожидалось | Описание | Severity | Статус | Ссылка |
|---|---|---|---|---|---|---|---|---|---|
| `DEF-001` | `PM-08-02` | 08 — Sync | 02 — Неверный формат месяца | 500 | 400 | Пример: неверный месяц даёт 500 вместо 400 | Major | Открыт | — |

Severity: `Blocker`, `Critical`, `Major`, `Minor`, `Trivial`.
Статус дефекта: `Открыт` → `В работе` → `Исправлен` → `Проверен` → `Закрыт`.

## 10. Артефакты автоматического прогона

Каталог `postman/reports/<run>/` после `npm run qa`:

| Файл | Назначение |
|---|---|
| `report.html` | Подробный отчёт: сводка, коллекции, проверки, тела упавших запросов |
| `report.md` | Тот же отчёт в Markdown — для PR, чата и ревью |
| `summary.md` | Короткая сводка для `$GITHUB_STEP_SUMMARY` |
| `junit.xml` | JUnit для CI и трекинга тестов |
| `result.json` | Машиночитаемая модель отчёта |
| `raw/*.json` | Сырые экспорты newman по коллекциям |
| `junit/*.xml` | JUnit-экспорт newman по коллекциям |
| `manifest.json` | Порядок коллекций, коды выхода, длительности, commit |
| `environment.json` | Рабочее окружение прогона (содержит JWT и пароль — не публиковать) |

В CI всё перечисленное, кроме `environment.json`, публикуется артефактом `postman-newman-report` и доступно в разделе Artifacts запуска.

## 11. Критерии приёмки прогона

- Все коллекции выполнены в порядке номеров `00 → 16` без пропусков.
- Нет упавших проверок и запросов в `report.html` / `report.md` (кроме явно пропущенных).
- `junit.xml` не содержит `failure`/`error`; артефакт отчёта приложен к запуску CI.
- `connectionId`, `token`, `goalId`, `transactionId`, `budgetId` заполнены автоматически — руками не вводятся.
- При падении заведён дефект с ID шага и ссылкой на прогон.

---

_Артефакт сгенерирован из `postman/collections`. Перегенерация: `cd postman && npm run checklist`._

