# Postman — чек-лист коллекции Finance App

> **Артефакт:** чек-листы API-коллекций Postman, подготовки набора данных PostgreSQL, CI-пайплайна, а также журналы ручного прогона и дефектов.
>
> **Источник:** `postman/collections` — **25** коллекций, **246** запросов, **474** проверок.
> **Сгенерировано:** 2026-12-22 17:10:21 (UTC).
>
> **Результаты прогона:** `qa-art` — **PASS** · 25 коллекций · 246 запросов · 474 проверок · упало: 0 · 1 мин 33 с.
> **Окружение:** `Finance App — local` · baseUrl `http://localhost:8080` · connectionId `698312db-123b-49a4-81e7-1cf044c72c8e` · прогон 2026-12-22T17:10:17.585Z.
>
> Файл генерируется автоматически из коллекций и переменных окружения. Для ручного заполнения используйте чекбоксы и журналы (разделы 8–9). Для обновления после правок коллекций: `npm run checklist`.
> Статусы ниже заполнены из результата автоматического прогона; перегенерировать с результатами: `npm run checklist -- --results reports/qa-art`.

## 1. Назначение и как пользоваться

Документ описывает полный набор проверок системы Finance App и служит чек-листом для ручного приёмочного прогона. Автоматический аналог — `npm run qa`: он сам готовит набор данных, запускает коллекции в порядке номеров и формирует отчёт newman.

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
| 01 | POST /v1/auth/login | 10 | 19 | — | да |
| 02 | GET /v1/auth/me | 4 | 5 | 01 | нет |
| 03 | GET /v1/categories | 4 | 6 | 01 | нет |
| 04 | POST /v1/goals | 7 | 13 | 01 | нет |
| 05 | GET /v1/goals | 8 | 19 | 01 | нет |
| 06 | GET /v1/goals/{goalId} | 4 | 5 | 01, 04 | нет |
| 07 | POST /v1/goals/{goalId}/contributions | 16 | 30 | 01, 04 | нет |
| 08 | POST /v1/sync/bank-connections/{connectionId} | 13 | 23 | 01 | нет |
| 09 | GET /v1/transactions | 6 | 14 | 01 | нет |
| 10 | GET /v1/transactions/{transactionId} | 4 | 5 | 01, 09 | нет |
| 11 | PUT /v1/transactions/{transactionId}/category | 11 | 21 | 01, 03, 09 | нет |
| 12 | POST /v1/budgets | 4 | 6 | 01, 03 | нет |
| 13 | GET /v1/budgets/{budgetId} | 4 | 5 | 01, 12 | нет |
| 14 | PUT /v1/budgets/{budgetId} | 4 | 5 | 01, 03, 12 | нет |
| 15 | GET Same Bank /v1/clients/{clientId}/users/{externalUserId}/transactions | 4 | 6 | — | нет |
| 16 | POST Same Bank /test/clients/{clientId}/users/{externalUserId}/transactions | 4 | 5 | — | нет |
| 17 | GET /v1/dashboard | 14 | 38 | 01, 03 | нет |
| 18 | GET /v1/notifications | 9 | 25 | 01, 03 | нет |
| 19 | Уведомления при достижении лимитов бюджета | 30 | 58 | 01 | нет |
| 20 | Автоматическая классификация операций | 17 | 34 | 01 | нет |
| 21 | GET /v1/transactions/{transactionId}/history | 21 | 41 | 01 | нет |
| 22 | Same Notification Service (push) | 13 | 29 | 01 | нет |
| 23 | Планировщик синхронизации (controlled scheduler run) | 21 | 32 | 01 | нет |
| 24 | POST /v1/auth/register | 12 | 28 | — | нет |

«Зависит от» — коллекции, которые должны выполниться раньше, чтобы шаг получил нужные переменные окружения. Блокирующие коллекции (00, 01) останавливают прогон: без JWT остальные шаги бессмысленны.

## 4. Набор данных (SQL)

В ветке нет API создания категорий и банковского подключения, поэтому предусловия создаются напрямую в PostgreSQL. Скрипты лежат в `postman/sql/`, ручная инструкция — `02_TEST_DATA_SETUP.md`.

### 4.1. Чек-лист подготовки данных

| ID | Проверка | Ожидаемый результат | Блокирующая | Статус |
|---|---|---|---|---|
| SQL-01 | Flyway-миграции применены | Все миграции V1…V13 имеют success = true. | да |  |
| SQL-02 | Bootstrap-пользователь существует и ACTIVE | Ровно одна строка, account_status = ACTIVE. | да |  |
| SQL-03 | Две активные EXPENSE-категории | >= 2 активные пользовательские категории EXPENSE (QA Groceries, QA Transport). | да |  |
| SQL-04 | Активное подключение SAME_BANK | Одна ACTIVE-строка; её id автоматически попадает в Postman-переменную connectionId. | да |  |
| SQL-05 | Набор данных проходит проверку 01_verify_dataset.sql | Все строки checks = PASS, скрипт завершается с кодом 0. | да |  |
| SQL-06 | Сброс QA-данных перед повторным прогоном | Удалены только бюджеты и QA-цели указанного пользователя; транзакции и подключение сохранены. | нет (нужен для повторного прогона) |  |
| SQL-07 | Транзакции импортированы после синхронизации | После коллекции 08 — 120 импортированных demo-операций. | да (после 08) |  |

### 4.2. SQL и проверки

#### SQL-01 — Flyway-миграции применены

**Назначение:** Схема БД соответствует ветке (V1–V13), иначе API-тесты бессмысленны.

**SQL / команда:**

```sql
SELECT installed_rank, version, description, success
FROM flyway_schema_history
ORDER BY installed_rank;
```

**Ожидаемый результат:** Все миграции V1…V13 имеют success = true.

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
- [x] `PM-01-05` **05 — Rate limit: неудачная попытка 1 из 5** — `POST /v1/auth/login` → 401 — ✅ PASS
  - проверки: «HTTP 401»; «UNAUTHORIZED»
- [x] `PM-01-06` **06 — Rate limit: неудачная попытка 2 из 5** — `POST /v1/auth/login` → 401 — ✅ PASS
  - проверки: «HTTP 401»; «UNAUTHORIZED»
- [x] `PM-01-07` **07 — Rate limit: неудачная попытка 3 из 5** — `POST /v1/auth/login` → 401 — ✅ PASS
  - проверки: «HTTP 401»; «UNAUTHORIZED»
- [x] `PM-01-08` **08 — Rate limit: неудачная попытка 4 из 5** — `POST /v1/auth/login` → 401 — ✅ PASS
  - проверки: «HTTP 401»; «UNAUTHORIZED»
- [x] `PM-01-09` **09 — Rate limit: неудачная попытка 5 из 5** — `POST /v1/auth/login` → 401 — ✅ PASS
  - проверки: «HTTP 401»; «UNAUTHORIZED»
- [x] `PM-01-10` **10 — Rate limit: шестая попытка возвращает 429** — `POST /v1/auth/login` → 429 — ✅ PASS
  - проверки: «HTTP 429»; «Rate limit error and Retry-After»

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

_Создание цели по текущему GoalCreate (name/targetMinor/deadline), обязательный Idempotency-Key, валидация схемы и бизнес-правила, повтор и конфликт ключа._

**Зависит от коллекций:** 01.

- [x] `PM-04-01` **01 — Создать цель** — `POST /v1/goals` → 201 — ✅ PASS
  - зависит от: коллекции 01
  - записывает в env: `goalCreateKey`, `goalId`
  - проверки: «HTTP 201 Created»; «Goal response matches current GoalView»
- [x] `PM-04-02` **02 — Нулевая targetMinor** — `POST /v1/goals` → 400 — ✅ PASS
  - зависит от: коллекции 01
  - проверки: «HTTP 400»; «Schema error identifies targetMinor»
- [x] `PM-04-03` **03 — Пропущен deadline** — `POST /v1/goals` → 400 — ✅ PASS
  - зависит от: коллекции 01
  - проверки: «HTTP 400»; «INVALID_REQUEST»
- [x] `PM-04-04` **04 — Прошедший deadline** — `POST /v1/goals` → 422 — ✅ PASS
  - зависит от: коллекции 01
  - проверки: «HTTP 422»; «DEADLINE_IN_PAST»
- [x] `PM-04-05` **05 — Без Idempotency-Key** — `POST /v1/goals` → 400 — ✅ PASS
  - зависит от: коллекции 01
  - проверки: «HTTP 400»
- [x] `PM-04-06` **06 — Повтор с тем же ключом** — `POST /v1/goals` → 201 — ✅ PASS
  - зависит от: коллекции 01
  - внутри коллекции: сначала 1. 01 — Создать цель
  - проверки: «HTTP 201 on replay»; «Replay returns the original goal id»
- [x] `PM-04-07` **07 — Тот же ключ с другим телом** — `POST /v1/goals` → 409 — ✅ PASS
  - зависит от: коллекции 01
  - внутри коллекции: сначала 1. 01 — Создать цель
  - проверки: «HTTP 409»; «CONFLICT»

### 05 — GET /v1/goals

_Текущий контракт: список целей возвращает массив всех целей пользователя без фильтров и курсоров. Проверяются схема GoalView, создание, пополнение до ACHIEVED, отражение статуса в списке и защита JWT._

**Зависит от коллекций:** 01.

- [x] `PM-05-01` **01 — Список целей — массив GoalView** — `GET /v1/goals` → 200 — ✅ PASS
  - зависит от: коллекции 01
  - проверки: «HTTP 200»; «List is a plain array»; «Every item has current GoalView fields»
- [x] `PM-05-02` **02 — Создать цель для списка A** — `POST /v1/goals` → 201 — ✅ PASS
  - зависит от: коллекции 01
  - записывает в env: `listKeyA`, `listGoalAId`
  - проверки: «HTTP 201»; «New goal is ACTIVE and independent»
- [x] `PM-05-03` **03 — Создать цель для списка B** — `POST /v1/goals` → 201 — ✅ PASS
  - зависит от: коллекции 01
  - записывает в env: `listKeyB`, `listGoalBId`
  - проверки: «HTTP 201»; «New goal is ACTIVE and independent»
- [x] `PM-05-04` **04 — Создать цель для списка C** — `POST /v1/goals` → 201 — ✅ PASS
  - зависит от: коллекции 01
  - записывает в env: `listKeyC`, `listGoalCId`
  - проверки: «HTTP 201»; «New goal is ACTIVE and independent»
- [x] `PM-05-05` **05 — Все созданные цели присутствуют** — `GET /v1/goals` → 200 — ✅ PASS
  - зависит от: коллекции 01
  - проверки: «HTTP 200»; «List contains all three created goals»; «All goals still expose contract fields»
- [x] `PM-05-06` **06 — Пополнить цель C до ACHIEVED** — `POST /v1/goals/{{listGoalCId}}/contributions` → 201 — ✅ PASS
  - зависит от: коллекции 01
  - внутри коллекции: сначала 4. 04 — Создать цель для списка C
  - записывает в env: `listAchieveKey`
  - проверки: «HTTP 201»; «Goal becomes ACHIEVED with full progress»
- [x] `PM-05-07` **07 — Список отражает ACHIEVED** — `GET /v1/goals` → 200 — ✅ PASS
  - зависит от: коллекции 01
  - внутри коллекции: сначала 4. 04 — Создать цель для списка C
  - проверки: «HTTP 200»; «Completed goal is still listed with ACHIEVED»; «Other goals stay ACTIVE»
- [x] `PM-05-08` **08 — Без JWT** — `GET /v1/goals` → 401 — ✅ PASS
  - проверки: «HTTP 401»; «UNAUTHORIZED»

### 06 — GET /v1/goals/{goalId}

_Проверка чтения цели, отсутствующего ресурса, формата UUID и защиты JWT._

**Зависит от коллекций:** 01, 04.

- [x] `PM-06-01` **01 — Получить созданную цель** — `GET /v1/goals/{{goalId}}` → 200 — ✅ PASS
  - зависит от: коллекции 01, 04
  - проверки: «HTTP 200»; «Requested goal matches current GoalView»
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

_Текущий контракт пополнения: {amountMinor}, Idempotency-Key обязателен, ответ {contributionId,amountMinor,createdAt,goal}. Повтор ключа возвращает 201; неактивная цель и превышение остатка — 422, конфликт тела ключа — 409._

**Зависит от коллекций:** 01, 04.

- [x] `PM-07-01` **01 — Малое пополнение** — `POST /v1/goals/{{goalId}}/contributions` → 201 — ✅ PASS
  - предусловия: Свежий goalId: перед повтором выполнить коллекцию 04
  - зависит от: коллекции 01, 04
  - записывает в env: `contributionKey`, `contributionId`, `remainingAmount`, `overRemainingAmount`
  - проверки: «HTTP 201»; «ContributionResult DTO»
- [x] `PM-07-02` **02 — Повтор с тем же Idempotency-Key** — `POST /v1/goals/{{goalId}}/contributions` → 201 — ✅ PASS
  - предусловия: Свежий goalId: перед повтором выполнить коллекцию 04
  - зависит от: коллекции 01, 04
  - внутри коллекции: сначала 1. 01 — Малое пополнение
  - проверки: «HTTP 201 on replay»; «Replay returns the same contribution»
- [x] `PM-07-03` **03 — Некорректная сумма** — `POST /v1/goals/{{goalId}}/contributions` → 400 — ✅ PASS
  - предусловия: Свежий goalId: перед повтором выполнить коллекцию 04
  - зависит от: коллекции 01, 04
  - проверки: «HTTP 400»; «Schema points to amountMinor»
- [x] `PM-07-04` **04 — Пополнение больше остатка** — `POST /v1/goals/{{goalId}}/contributions` → 422 — ✅ PASS
  - предусловия: Свежий goalId: перед повтором выполнить коллекцию 04
  - зависит от: коллекции 01, 04
  - внутри коллекции: сначала 1. 01 — Малое пополнение
  - проверки: «HTTP 422»; «Oversized contribution is rejected with reason»
- [x] `PM-07-05` **05 — Довести цель до выполнения** — `POST /v1/goals/{{goalId}}/contributions` → 201 — ✅ PASS
  - предусловия: Свежий goalId: перед повтором выполнить коллекцию 04
  - зависит от: коллекции 01, 04
  - внутри коллекции: сначала 1. 01 — Малое пополнение
  - проверки: «HTTP 201»; «Goal is ACHIEVED at target»
- [x] `PM-07-06` **06 — Пополнение завершённой цели** — `POST /v1/goals/{{goalId}}/contributions` → 422 — ✅ PASS
  - предусловия: Свежий goalId: перед повтором выполнить коллекцию 04
  - зависит от: коллекции 01, 04
  - проверки: «HTTP 422»; «GOAL_NOT_ACTIVE»
- [x] `PM-07-07` **07 — Отдельная цель для последовательных взносов** — `POST /v1/goals` → 201 — ✅ PASS
  - предусловия: Свежий goalId: перед повтором выполнить коллекцию 04
  - зависит от: коллекции 01
  - записывает в env: `seqGoalCreateKey`, `seqGoalId`
  - проверки: «HTTP 201»; «New active goal starts at zero progress»
- [x] `PM-07-08` **08 — Первый взнос 100 из 1000** — `POST /v1/goals/{{seqGoalId}}/contributions` → 201 — ✅ PASS
  - предусловия: Свежий goalId: перед повтором выполнить коллекцию 04
  - зависит от: коллекции 01
  - внутри коллекции: сначала 7. 07 — Отдельная цель для последовательных взносов
  - записывает в env: `seqKey1`
  - проверки: «HTTP 201»; «Progress recalculated after first contribution»
- [x] `PM-07-09` **09 — Второй взнос 200 (накоплено 300)** — `POST /v1/goals/{{seqGoalId}}/contributions` → 201 — ✅ PASS
  - предусловия: Свежий goalId: перед повтором выполнить коллекцию 04
  - зависит от: коллекции 01
  - внутри коллекции: сначала 7. 07 — Отдельная цель для последовательных взносов
  - проверки: «HTTP 201»; «Cumulative progress after second contribution»
- [x] `PM-07-10` **10 — Третий взнос 300 (накоплено 600)** — `POST /v1/goals/{{seqGoalId}}/contributions` → 201 — ✅ PASS
  - предусловия: Свежий goalId: перед повтором выполнить коллекцию 04
  - зависит от: коллекции 01
  - внутри коллекции: сначала 7. 07 — Отдельная цель для последовательных взносов
  - проверки: «HTTP 201»; «Cumulative progress after third contribution»
- [x] `PM-07-11` **11 — Повтор Idempotency-Key с другим телом** — `POST /v1/goals/{{seqGoalId}}/contributions` → 409 — ✅ PASS
  - предусловия: Свежий goalId: перед повтором выполнить коллекцию 04
  - зависит от: коллекции 01
  - внутри коллекции: сначала 7. 07 — Отдельная цель для последовательных взносов; 8. 08 — Первый взнос 100 из 1000
  - проверки: «HTTP 409»; «CONFLICT»
- [x] `PM-07-12` **12 — Нулевая сумма на активной цели** — `POST /v1/goals/{{seqGoalId}}/contributions` → 400 — ✅ PASS
  - предусловия: Свежий goalId: перед повтором выполнить коллекцию 04
  - зависит от: коллекции 01
  - внутри коллекции: сначала 7. 07 — Отдельная цель для последовательных взносов
  - проверки: «HTTP 400»; «Validation error points to amountMinor»
- [x] `PM-07-13` **13 — Отрицательная сумма** — `POST /v1/goals/{{seqGoalId}}/contributions` → 400 — ✅ PASS
  - предусловия: Свежий goalId: перед повтором выполнить коллекцию 04
  - зависит от: коллекции 01
  - внутри коллекции: сначала 7. 07 — Отдельная цель для последовательных взносов
  - проверки: «HTTP 400»; «Negative amount rejected with amountMinor error»
- [x] `PM-07-14` **14 — Логин второго пользователя** — `POST /v1/auth/login` → 200 — ✅ PASS
  - предусловия: Свежий goalId: перед повтором выполнить коллекцию 04
  - записывает в env: `otherUserToken`
  - проверки: «HTTP 200»
- [x] `PM-07-15` **15 — Пополнение чужой цели запрещено** — `POST /v1/goals/{{seqGoalId}}/contributions` → 404 — ✅ PASS
  - предусловия: Свежий goalId: перед повтором выполнить коллекцию 04
  - внутри коллекции: сначала 7. 07 — Отдельная цель для последовательных взносов; 14. 14 — Логин второго пользователя
  - проверки: «HTTP 404 for another user»
- [x] `PM-07-16` **16 — Чужой запрос не изменил цель** — `GET /v1/goals/{{seqGoalId}}` → 200 — ✅ PASS
  - предусловия: Свежий goalId: перед повтором выполнить коллекцию 04
  - зависит от: коллекции 01
  - внутри коллекции: сначала 7. 07 — Отдельная цель для последовательных взносов
  - проверки: «HTTP 200»; «No side effects after rejected contributions»

### 08 — POST /v1/sync/bank-connections/{connectionId}

_Интеграционный сценарий backend ↔ Same Bank: успешный импорт, формат месяца, несуществующее подключение и повторный импорт. Сценарий 409 при параллельном запуске не включён в последовательный набор, так как требует одновременных запросов. Расширение (запросы 05–13): ошибка внешнего API HTTP 500 через QA-инъекцию Same Bank (/test/faults), проверка сохранности уже импортированных данных, восстановление синхронизации после снятия сбоя, частичная ошибка на подключении ext-user-invalid (3 валидные + 4 невалидные операции) и повторный запуск без дублей. Таймаут Same Bank не воспроизводится через публичный HTTP API, потому что у RestClient backend нет настроенного read-timeout — сценарий вынесен в интеграционные тесты (см. postman/README.md). Требуется активная строка bank_connections с external_account_id=ext-user-1 и external_user_id=ext-user-1. Same Bank должен быть доступен и использовать тот же SAME_BANK_SERVICE_TOKEN, что и backend. invalidConnectionId создаётся postman/sql/03_prepare_scenarios.sql и подставляется qa-run._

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
- [x] `PM-08-05` **05 — Зафиксировать состояние транзакции до сбоя** — `GET /v1/transactions?month={{month}}&limit=1` → 200 — ✅ PASS
  - зависит от: коллекции 01
  - внутри коллекции: сначала 1. 01 — Запустить синхронизацию
  - записывает в env: `syncGuardTransactionId`, `syncGuardVersion`, `syncGuardCategoryId`
  - проверки: «HTTP 200»; «There is an imported transaction to guard»
- [x] `PM-08-06` **06 — Включить QA-сбой Same Bank HTTP 500** — `POST /test/faults` → 200 — ✅ PASS
  - проверки: «HTTP 200»
- [x] `PM-08-07` **07 — Синхронизация при HTTP 500 завершается FAILED** — `POST /v1/sync/bank-connections/{{connectionId}}?month={{month}}` → 200 — ✅ PASS
  - предусловия: SQL-набор данных: активная запись bank_connections (connectionId)
  - зависит от: коллекции 01
  - внутри коллекции: сначала 1. 01 — Запустить синхронизацию
  - записывает в env: `syncFailedRunId`
  - проверки: «HTTP 200 with FAILED run»; «External API error is recorded as FAILED without inserts»
- [x] `PM-08-08` **08 — Снять QA-сбой Same Bank** — `DELETE /test/faults` → 200 — ✅ PASS
  - проверки: «HTTP 200»
- [x] `PM-08-09` **09 — Ранее сохранённая транзакция не повреждена** — `GET /v1/transactions/{{syncGuardTransactionId}}` → 200 — ✅ PASS
  - зависит от: коллекции 01
  - внутри коллекции: сначала 5. 05 — Зафиксировать состояние транзакции до сбоя
  - проверки: «HTTP 200»; «Version and category are unchanged after failed sync»
- [x] `PM-08-10` **10 — Восстановление синхронизации после сбоя** — `POST /v1/sync/bank-connections/{{connectionId}}?month={{month}}` → 200 — ✅ PASS
  - предусловия: SQL-набор данных: активная запись bank_connections (connectionId)
  - зависит от: коллекции 01
  - внутри коллекции: сначала 1. 01 — Запустить синхронизацию
  - проверки: «HTTP 200»; «Sync recovers and deduplicates demo operations»
- [x] `PM-08-11` **11 — Частичная ошибка: подключение с невалидными операциями** — `POST /v1/sync/bank-connections/{{invalidConnectionId}}?month={{month}}` → 200 — ✅ PASS
  - предусловия: Нет invalidConnectionId: выполните postman/sql/03_prepare_scenarios.sql через qa-run.
  - зависит от: коллекции 01
  - внутри коллекции: сначала 1. 01 — Запустить синхронизацию
  - записывает в env: `partialRunId`
  - проверки: «HTTP 200»; «Partial success: 3 valid processed, 4 invalid rejected»
- [x] `PM-08-12` **12 — Данные после частичной ошибки не повреждены** — `GET /v1/transactions/{{syncGuardTransactionId}}` → 200 — ✅ PASS
  - зависит от: коллекции 01
  - внутри коллекции: сначала 5. 05 — Зафиксировать состояние транзакции до сбоя
  - проверки: «HTTP 200»; «Guard transaction is still intact»
- [x] `PM-08-13` **13 — Повторная частичная синхронизация без дублей** — `POST /v1/sync/bank-connections/{{invalidConnectionId}}?month={{month}}` → 200 — ✅ PASS
  - зависит от: коллекции 01
  - внутри коллекции: сначала 11. 11 — Частичная ошибка: подключение с невалидными операциями; 1. 01 — Запустить синхронизацию
  - проверки: «HTTP 200»; «Repeated partial sync does not duplicate valid records»

### 09 — GET /v1/transactions

_Текущий GET /v1/transactions: cursor page of Operation (amountMinor/direction/category), limit 1..100, month, nextCursor. Фильтры type/categoryId в публичном контракте отсутствуют._

**Зависит от коллекций:** 01.

- [x] `PM-09-01` **01 — Транзакции за месяц** — `GET /v1/transactions?month={{month}}&limit=10` → 200 — ✅ PASS
  - зависит от: коллекции 01
  - записывает в env: `month`, `transactionId`, `transactionVersion`, `transactionCategoryId`, `transactionPage1Ids`, `transactionNextCursor`
  - проверки: «HTTP 200»; «TransactionPage shape»; «Every item uses current Transaction DTO»; «Seed transaction available»
- [x] `PM-09-02` **02 — Следующая страница по курсору** — `GET /v1/transactions?month={{month}}&limit=10&cursor={{transactionNextCursor}}` → 200 — ✅ PASS
  - зависит от: коллекции 01
  - внутри коллекции: сначала 1. 01 — Транзакции за месяц
  - записывает в env: `month`
  - проверки: «HTTP 200»; «Next page has no duplicates from first page»
- [x] `PM-09-03` **03 — Граница limit=100** — `GET /v1/transactions?month={{month}}&limit=100` → 200 — ✅ PASS
  - зависит от: коллекции 01
  - записывает в env: `month`
  - проверки: «HTTP 200»; «Limit 100 accepted and page bounded»
- [x] `PM-09-04` **04 — limit=101 отклоняется** — `GET /v1/transactions?month={{month}}&limit=101` → 400 — ✅ PASS
  - зависит от: коллекции 01
  - записывает в env: `month`
  - проверки: «HTTP 400»; «INVALID_REQUEST»
- [x] `PM-09-05` **05 — limit=0 отклоняется** — `GET /v1/transactions?month={{month}}&limit=0` → 400 — ✅ PASS
  - зависит от: коллекции 01
  - записывает в env: `month`
  - проверки: «HTTP 400»; «INVALID_REQUEST»
- [x] `PM-09-06` **06 — Некорректный cursor** — `GET /v1/transactions?month={{month}}&cursor=bad-cursor` → 400 — ✅ PASS
  - зависит от: коллекции 01
  - записывает в env: `month`
  - проверки: «HTTP 400»; «INVALID_REQUEST»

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

_Проверка смены категории и защиты от конкурентного обновления по version. Контракт запроса: {categoryId, version} (без reason). Контракт ответа: {transaction, affectedCategories}, где transaction — операция с вложенной категорией (transaction.category.id) и новой версией. Расширение (запросы 05–11): несуществующая категория (422 CATEGORY_UNAVAILABLE), повторное назначение той же категории (200 без изменения версии и без affectedCategories), смена на другую категорию с проверкой фактического пересчёта расходов по категориям через дашборд и появлением записи в истории изменений. Зависимости: перед запуском выполнить GET /v1/categories и GET /v1/transactions/{transactionId}. Для корректного позитивного изменения нужно не менее двух активных EXPENSE-категорий и актуальная transactionVersion. Запрос 02 использует исходную версию, сохранённую до запроса 01._

**Зависит от коллекций:** 01, 03, 09.

- [x] `PM-11-01` **01 — Изменить категорию** — `PUT /v1/transactions/{{transactionId}}/category` → 200 — ✅ PASS
  - предусловия: Перед запуском выполните GET /v1/categories и создайте минимум две активные EXPENSE-категории в БД.; Не менее двух активных EXPENSE-категорий (SQL 00_prepare_dataset.sql)
  - зависит от: коллекции 01, 03, 09
  - записывает в env: `categoryId`, `transactionVersionBeforeChange`, `transactionVersion`, `transactionCategoryId`, `assignAmountMinor`, `assignCurrentCategoryId`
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
- [x] `PM-11-05` **05 — Несуществующая категория** — `PUT /v1/transactions/{{transactionId}}/category` → 422 — ✅ PASS
  - предусловия: Не менее двух активных EXPENSE-категорий (SQL 00_prepare_dataset.sql)
  - зависит от: коллекции 01, 09
  - внутри коллекции: сначала 1. 01 — Изменить категорию
  - проверки: «HTTP 422»; «Unavailable category violates business rule»
- [x] `PM-11-06` **06 — Повторное назначение той же категории** — `PUT /v1/transactions/{{transactionId}}/category` → 200 — ✅ PASS
  - предусловия: У операции нет категории — выполните запрос 01.; Не менее двух активных EXPENSE-категорий (SQL 00_prepare_dataset.sql)
  - зависит от: коллекции 01, 09
  - внутри коллекции: сначала 1. 01 — Изменить категорию
  - записывает в env: `assignVersionBeforeSame`
  - проверки: «HTTP 200»; «Same category is a no-op»
- [x] `PM-11-07` **07 — Дашборд до смены категории** — `GET /v1/dashboard?month={{month}}` → 200 — ✅ PASS
  - предусловия: Не менее двух активных EXPENSE-категорий (SQL 00_prepare_dataset.sql)
  - зависит от: коллекции 01
  - записывает в env: `month`, `assignBeforeMap`, `assignBeforeTotal`
  - проверки: «HTTP 200»
- [x] `PM-11-08` **08 — Изменить категорию на другую** — `PUT /v1/transactions/{{transactionId}}/category` → 200 — ✅ PASS
  - предусловия: Выполните коллекцию 03 (GET /v1/categories) перед 11.; Не менее двух активных EXPENSE-категорий (SQL 00_prepare_dataset.sql)
  - зависит от: коллекции 01, 03, 09
  - записывает в env: `assignOldCategoryId`, `assignNewCategoryId`, `assignTargetCategoryId`, `assignVersionBefore`, `assignChangeAt`, `transactionVersion`, `transactionCategoryId`
  - проверки: «HTTP 200»; «Category changed to the other active category»; «Affected categories include the new category»
- [x] `PM-11-09` **09 — Расходы по категориям пересчитаны** — `GET /v1/dashboard?month={{month}}` → 200 — ✅ PASS
  - предусловия: Не менее двух активных EXPENSE-категорий (SQL 00_prepare_dataset.sql)
  - зависит от: коллекции 01
  - внутри коллекции: сначала 7. 07 — Дашборд до смены категории; 1. 01 — Изменить категорию; 8. 08 — Изменить категорию на другую
  - проверки: «HTTP 200»; «Old category spend decreased by transaction amount»; «New category spend increased by transaction amount»; «Total spend is unchanged»
- [x] `PM-11-10` **10 — Появилась запись в истории изменений** — `GET /v1/transactions/{{transactionId}}/history` → 200 — ✅ PASS
  - предусловия: Не менее двух активных EXPENSE-категорий (SQL 00_prepare_dataset.sql)
  - зависит от: коллекции 01, 09
  - внутри коллекции: сначала 8. 08 — Изменить категорию на другую
  - записывает в env: `assignEventId`
  - проверки: «HTTP 200»; «Newest history record corresponds to this change»
- [x] `PM-11-11` **11 — Старая и новая категории в истории** — `GET /v1/history/{{assignEventId}}` → 200 — ✅ PASS
  - предусловия: Не менее двух активных EXPENSE-категорий (SQL 00_prepare_dataset.sql)
  - зависит от: коллекции 01, 09
  - внутри коллекции: сначала 8. 08 — Изменить категорию на другую; 10. 10 — Появилась запись в истории изменений
  - проверки: «HTTP 200»; «History records old and new categories»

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

### 15 — GET Same Bank /v1/clients/{clientId}/users/{externalUserId}/transactions

_Проверка защищённой выдачи транзакций Same Bank, пагинации по cursor, формата месяца и service token. Same Bank поднимает демо-пользователя ext-user-1 и 120 текущих записей при старте сервиса. В Postman Environment externalUserId должен быть ext-user-1._

- [x] `PM-15-01` **01 — Первая страница** — `GET /v1/clients/{{sameBankClientId}}/users/{{externalUserId}}/transactions?month={{month}}&limit=10` → 200 — ✅ PASS
  - записывает в env: `month`, `sameBankCursor`, `sameBankFirstIds`
  - проверки: «HTTP 200»; «First page and cursor»
- [x] `PM-15-02` **02 — Следующая страница** — `GET /v1/clients/{{sameBankClientId}}/users/{{externalUserId}}/transactions?month={{month}}&limit=10&cursor={{sameBankCursor}}` → 200 — ✅ PASS
  - внутри коллекции: сначала 1. 01 — Первая страница
  - записывает в env: `month`
  - проверки: «HTTP 200»; «Cursor moves to another page»
- [x] `PM-15-03` **03 — Некорректный month** — `GET /v1/clients/{{sameBankClientId}}/users/{{externalUserId}}/transactions?month=2026-99` → 400 — ✅ PASS
  - проверки: «HTTP 400»
- [x] `PM-15-04` **04 — Без service token** — `GET /v1/clients/{{sameBankClientId}}/users/{{externalUserId}}/transactions?month={{month}}` → 401 — ✅ PASS
  - записывает в env: `month`
  - проверки: «HTTP 401»

### 16 — POST Same Bank /test/clients/{clientId}/users/{externalUserId}/transactions

_Проверка тестового upsert-эндпоинта Same Bank: создание, повторная отправка, обновление по тому же id и обязательность service token. Контроллер не содержит прикладной валидации BankTransaction; HTTP 200 не доказывает сохранение всех полей. Проверяйте фактическое состояние через коллекцию 15 — GET Same Bank transactions. POST возвращает void без представления созданного объекта._

- [x] `PM-16-01` **01 — Добавить операцию** — `POST /test/clients/{{sameBankClientId}}/users/{{externalUserId}}/transactions` → 200 — ✅ PASS
  - записывает в env: `month`, `bankOperationAt`
  - проверки: «HTTP 200»
- [x] `PM-16-02` **02 — Повторная отправка того же payload** — `POST /test/clients/{{sameBankClientId}}/users/{{externalUserId}}/transactions` → 200 — ✅ PASS
  - внутри коллекции: сначала 1. 01 — Добавить операцию
  - проверки: «HTTP 200»
- [x] `PM-16-03` **03 — Upsert с тем же id и другой суммой** — `POST /test/clients/{{sameBankClientId}}/users/{{externalUserId}}/transactions` → 200 — ✅ PASS
  - внутри коллекции: сначала 1. 01 — Добавить операцию
  - проверки: «HTTP 200»; «Updated upsert is visible in GET result»
- [x] `PM-16-04` **04 — Без service token** — `POST /test/clients/{{sameBankClientId}}/users/{{externalUserId}}/transactions` → 401 — ✅ PASS
  - записывает в env: `month`, `bankOperationAt`
  - проверки: «HTTP 401»

### 17 — GET /v1/dashboard

_Системная проверка дашборда: структура ответа, месяц/валюта, числовая сходимость totalSpentMinor = сумма категорий + uncategorized, топ крупных расходов, месяц без операций и пересчёт показателей после ручной смены категории. Числовые ожидания считаются как дельта к состоянию до запросов, поэтому коллекция не зависит от накопленных данных. За прогон создаются пять операций с фиксированными external id qa-dash-*; дельта расходов ровно 158506 minor (10000 + 25050 + 123456). Выделенный месяц {{qaMonth}} (2030-01) намеренно не имеет бюджета: проверяется budget=null и статистика категорий с limitMinor=0. Перед прогоном выполните postman/sql/03_prepare_scenarios.sql — она очищает операции qa-* и бюджеты 2030-01._

**Зависит от коллекций:** 01, 03.

- [x] `PM-17-01` **01 — Дашборд выделенного месяца (базовая структура)** — `GET /v1/dashboard?month={{qaMonth}}` → 200 — ✅ PASS
  - зависит от: коллекции 01
  - записывает в env: `dashboardBaselineTotal`, `dashboardBaselineUncategorized`, `dashboardBaselineCategories`
  - проверки: «HTTP 200»; «Dashboard has required top-level fields»; «Numeric totals are integers and non-negative»; «Dedicated month has no budget»; «totalSpent = categorized + uncategorized»; «Category usage shape and arithmetic»; «topExpenses sorted by amount desc»
- [x] `PM-17-02` **02 — Некорректный месяц** — `GET /v1/dashboard?month=2030-13` → 400 — ✅ PASS
  - зависит от: коллекции 01
  - проверки: «HTTP 400»; «Error contract»
- [x] `PM-17-03` **03 — Same Bank: расход A (100.00)** — `POST /test/clients/{{sameBankClientId}}/users/{{externalUserId}}/transactions` → 200 — ✅ PASS
  - проверки: «HTTP 200»
- [x] `PM-17-04` **04 — Same Bank: расход B (250.50)** — `POST /test/clients/{{sameBankClientId}}/users/{{externalUserId}}/transactions` → 200 — ✅ PASS
  - проверки: «HTTP 200»
- [x] `PM-17-05` **05 — Same Bank: крупный расход C (1234.56)** — `POST /test/clients/{{sameBankClientId}}/users/{{externalUserId}}/transactions` → 200 — ✅ PASS
  - проверки: «HTTP 200»
- [x] `PM-17-06` **06 — Same Bank: доход (не входит в расходы)** — `POST /test/clients/{{sameBankClientId}}/users/{{externalUserId}}/transactions` → 200 — ✅ PASS
  - проверки: «HTTP 200»
- [x] `PM-17-07` **07 — Same Bank: PENDING-расход (не входит в расходы)** — `POST /test/clients/{{sameBankClientId}}/users/{{externalUserId}}/transactions` → 200 — ✅ PASS
  - проверки: «HTTP 200»
- [x] `PM-17-08` **08 — Синхронизировать выделенный месяц** — `POST /v1/sync/bank-connections/{{connectionId}}?month={{qaMonth}}` → 200 — ✅ PASS
  - предусловия: Задайте connectionId (dataset qa-run или вручную).; SQL-набор данных: активная запись bank_connections (connectionId)
  - зависит от: коллекции 01
  - записывает в env: `dashboardSyncRunId`, `dashboardSyncInserted`
  - проверки: «HTTP 200»; «Sync completed successfully»
- [x] `PM-17-09` **09 — Найти созданные операции** — `GET /v1/transactions?month={{qaMonth}}&limit=100` → 200 — ✅ PASS
  - зависит от: коллекции 01
  - записывает в env: `dashboardExpenseAId`, `dashboardExpenseAVersion`, `dashboardExpenseCId`, `dashboardPendingId`
  - проверки: «HTTP 200»; «All five seeded operations are present»; «Seeded operations have expected current DTO values»
- [x] `PM-17-10` **10 — Дашборд после импорта: числовые значения** — `GET /v1/dashboard?month={{qaMonth}}` → 200 — ✅ PASS
  - зависит от: коллекции 01
  - внутри коллекции: сначала 1. 01 — Дашборд выделенного месяца (базовая структура); 9. 09 — Найти созданные операции
  - записывает в env: `dashboardAfterImportTotal`, `dashboardAfterImportUncategorized`
  - проверки: «HTTP 200»; «totalSpentMinor increased by exactly 158506»; «uncategorizedSpentMinor increased by exactly 158506»; «Income and PENDING expense are excluded»; «Top expense is the seeded 1234.56 expense»; «Categories unchanged before manual assignment»
- [x] `PM-17-11` **11 — Ручная смена категории операции A** — `PUT /v1/transactions/{{dashboardExpenseAId}}/category` → 200 — ✅ PASS
  - предусловия: Выполните коллекцию 03 (GET /v1/categories) перед 17.
  - зависит от: коллекции 01, 03
  - внутри коллекции: сначала 9. 09 — Найти созданные операции
  - проверки: «HTTP 200»; «Category assigned and version incremented»; «Affected category is returned with recalculated spend»
- [x] `PM-17-12` **12 — Дашборд после смены категории** — `GET /v1/dashboard?month={{qaMonth}}` → 200 — ✅ PASS
  - зависит от: коллекции 01, 03
  - внутри коллекции: сначала 10. 10 — Дашборд после импорта: числовые значения; 1. 01 — Дашборд выделенного месяца (базовая структура)
  - проверки: «HTTP 200»; «Total spend does not change when only category changes»; «Uncategorized spend drops by exactly 10000»; «Category spend grows by exactly 10000»; «Zero limit produces null usedBasisPoints and negative remaining»; «Total invariant still holds»
- [x] `PM-17-13` **13 — Дашборд за месяц без операций** — `GET /v1/dashboard?month={{emptyMonth}}` → 200 — ✅ PASS
  - зависит от: коллекции 01
  - проверки: «HTTP 200»; «Empty month has zero totals and empty arrays»
- [x] `PM-17-14` **14 — Дашборд без JWT** — `GET /v1/dashboard?month={{qaMonth}}` → 401 — ✅ PASS
  - проверки: «HTTP 401»; «Unauthorized error contract»

### 18 — GET /v1/notifications

_Проверка read-API уведомлений: список, детали по id, пагинация, структура, пустой список у другого пользователя, изоляция доступа, отсутствие JWT и несуществующее уведомление. Данные готовит postman/sql/03_prepare_scenarios.sql: три уведомления с фиксированными id за {{notificationMonth}} (2030-02) и второй пользователь qa-other@example.com без уведомлений. Коллекция сама логинит второго пользователя и сохраняет otherUserToken. Контракт: список возвращает EventCursor.Page {items:[{id,type,text,createdAt}], nextCursor}; детали добавляют month, category, spentMinor, limitMinor, currency, objectUrl. Пагинация проверяется limit=2: в 2030-02 ровно три живых фикстуры, поэтому вторая страница не пуста и не пересекается с первой._

**Зависит от коллекций:** 01, 03.

- [x] `PM-18-01` **01 — Логин второго пользователя (для проверок изоляции)** — `POST /v1/auth/login` → 200 — ✅ PASS
  - записывает в env: `otherUserToken`
  - проверки: «HTTP 200»; «Second user token issued»
- [x] `PM-18-02` **02 — Список уведомлений основного пользователя** — `GET /v1/notifications?limit=100` → 200 — ✅ PASS
  - зависит от: коллекции 01
  - записывает в env: `notificationCount`
  - проверки: «HTTP 200»; «Notification page shape»; «Every summary has id/type/text/createdAt»; «Notifications are ordered newest first»; «All three fixtures are present»
- [x] `PM-18-03` **03 — Уведомление по идентификатору (структура и значения)** — `GET /v1/notifications/{{notificationFixture80Id}}` → 200 — ✅ PASS
  - зависит от: коллекции 01, 03
  - проверки: «HTTP 200»; «Detail contract»; «Detail matches prepared fixture exactly»; «objectUrl points to the budget of the notification month»
- [x] `PM-18-04` **04 — Первая страница пагинации (limit=2)** — `GET /v1/notifications?limit=2` → 200 — ✅ PASS
  - зависит от: коллекции 01
  - записывает в env: `notificationCursor`, `notificationPage1Ids`
  - проверки: «HTTP 200»; «First page respects limit»
- [x] `PM-18-05` **05 — Вторая страница пагинации** — `GET /v1/notifications?limit=2&cursor={{notificationCursor}}` → 200 — ✅ PASS
  - зависит от: коллекции 01
  - внутри коллекции: сначала 4. 04 — Первая страница пагинации (limit=2)
  - проверки: «HTTP 200»; «Second page is not empty»; «Pages do not intersect»; «Second page does not exceed page size»
- [x] `PM-18-06` **06 — Пустой список уведомлений другого пользователя** — `GET /v1/notifications` → 200 — ✅ PASS
  - предусловия: Выполните запрос 01 — логин второго пользователя.
  - внутри коллекции: сначала 1. 01 — Логин второго пользователя (для проверок изоляции)
  - проверки: «HTTP 200»; «Other user has no notifications»
- [x] `PM-18-07` **07 — Чужое уведомление недоступно** — `GET /v1/notifications/{{notificationFixture80Id}}` → 404 — ✅ PASS
  - внутри коллекции: сначала 1. 01 — Логин второго пользователя (для проверок изоляции)
  - проверки: «HTTP 404»; «Ownership is not distinguishable from absence»
- [x] `PM-18-08` **08 — Список уведомлений без JWT** — `GET /v1/notifications` → 401 — ✅ PASS
  - проверки: «HTTP 401»; «Unauthorized error contract»
- [x] `PM-18-09` **09 — Несуществующее уведомление** — `GET /v1/notifications/00000000-0000-4000-8000-000000000999` → 404 — ✅ PASS
  - зависит от: коллекции 01
  - проверки: «HTTP 404»; «Not found error contract»

### 19 — Уведомления при достижении лимитов бюджета

_Проверка формирования уведомлений BudgetLimitService при пересечении порогов 80% и 100%: расходы ниже порога, достижение 80%, достижение 100%, превышение 100%, повторное достижение того же порога, отсутствие дублей, пересчёт после смены категории и сохранение уведомления (доступно через GET /v1/notifications/{id}). Данные: месяц {{limitMonth}} (2030-03), бюджет 1000 RUB, по 500 RUB на QA Groceries и QA Transport (postman/sql/03_prepare_scenarios.sql). Коллекция создаёт шесть расходов через Same Bank и синхронизирует их, затем меняет категории через публичный API. Пороговые значения: 39800/50000=79.6% (ниже 80), 40100/50000=80.2% (80), 50100/50000=100.2% (100), 55100/50000=110.2% (превышение без нового уведомления). Затем расходы переносятся в QA Transport до 39800 (79.6%), и повторное достижение 80% (45800) и 100% (75800) не создаёт дублей благодаря UNIQUE (user_id, category_id, period_month, threshold). Важно: сценарий изменяет только выделенный месяц 2030-03; перед прогоном выполните 03_prepare_scenarios.sql, иначе повторный запуск не изменит расходы (синхронизация вернёт unchanged)._

**Зависит от коллекций:** 01.

- [x] `PM-19-01` **01 — Категории QA (по именам)** — `GET /v1/categories` → 200 — ✅ PASS
  - зависит от: коллекции 01
  - записывает в env: `limitGroceriesId`, `limitTransportId`
  - проверки: «HTTP 200»; «QA categories are available»
- [x] `PM-19-02` **02 — Same Bank: расход T1 398.00** — `POST /test/clients/{{sameBankClientId}}/users/{{externalUserId}}/transactions` → 200 — ✅ PASS
  - проверки: «HTTP 200»
- [x] `PM-19-03` **03 — Same Bank: расход T2 3.00** — `POST /test/clients/{{sameBankClientId}}/users/{{externalUserId}}/transactions` → 200 — ✅ PASS
  - проверки: «HTTP 200»
- [x] `PM-19-04` **04 — Same Bank: расход T3 100.00** — `POST /test/clients/{{sameBankClientId}}/users/{{externalUserId}}/transactions` → 200 — ✅ PASS
  - проверки: «HTTP 200»
- [x] `PM-19-05` **05 — Same Bank: расход T4 50.00** — `POST /test/clients/{{sameBankClientId}}/users/{{externalUserId}}/transactions` → 200 — ✅ PASS
  - проверки: «HTTP 200»
- [x] `PM-19-06` **06 — Same Bank: расход T5 60.00** — `POST /test/clients/{{sameBankClientId}}/users/{{externalUserId}}/transactions` → 200 — ✅ PASS
  - проверки: «HTTP 200»
- [x] `PM-19-07` **07 — Same Bank: расход T6 300.00** — `POST /test/clients/{{sameBankClientId}}/users/{{externalUserId}}/transactions` → 200 — ✅ PASS
  - проверки: «HTTP 200»
- [x] `PM-19-08` **08 — Синхронизировать расходы 2030-03** — `POST /v1/sync/bank-connections/{{connectionId}}?month={{limitMonth}}` → 200 — ✅ PASS
  - предусловия: SQL-набор данных: активная запись bank_connections (connectionId)
  - зависит от: коллекции 01
  - проверки: «HTTP 200»; «Six expenses imported without classification side effects»
- [x] `PM-19-09` **09 — Найти шесть расходов и сохранить версии** — `GET /v1/transactions?month={{limitMonth}}&limit=100` → 200 — ✅ PASS
  - зависит от: коллекции 01
  - записывает в env: `limitTx`
  - проверки: «HTTP 200»; «Six prepared expenses are present and uncategorized»
- [x] `PM-19-10` **10 — Базовое число уведомлений** — `GET /v1/notifications?limit=100` → 200 — ✅ PASS
  - зависит от: коллекции 01
  - записывает в env: `limitNotifBaseline`
  - проверки: «HTTP 200»; «Fixture notifications are present before scenario»
- [x] `PM-19-11` **11 — T1: расходы ниже 80% (39800/50000)** — `PUT /v1/transactions/{{limitTx1Id}}/category` → 200 — ✅ PASS
  - зависит от: коллекции 01
  - внутри коллекции: сначала 1. 01 — Категории QA (по именам)
  - записывает в env: `limitTx1Version`
  - проверки: «HTTP 200»; «Groceries spend is 39800 minor (79.6%)»
- [x] `PM-19-12` **12 — Уведомлений нет после 79.6%** — `GET /v1/notifications?limit=100` → 200 — ✅ PASS
  - зависит от: коллекции 01
  - внутри коллекции: сначала 10. 10 — Базовое число уведомлений
  - проверки: «HTTP 200»; «No notification below 80%»
- [x] `PM-19-13` **13 — T2: достижение 80% (40100/50000)** — `PUT /v1/transactions/{{limitTx2Id}}/category` → 200 — ✅ PASS
  - зависит от: коллекции 01
  - внутри коллекции: сначала 1. 01 — Категории QA (по именам)
  - записывает в env: `limitTx2Version`
  - проверки: «HTTP 200»; «Groceries spend is 40100 minor (80.2%)»
- [x] `PM-19-14` **14 — Появилось уведомление 80%** — `GET /v1/notifications?limit=100` → 200 — ✅ PASS
  - зависит от: коллекции 01
  - внутри коллекции: сначала 10. 10 — Базовое число уведомлений
  - записывает в env: `limitNotif80Id`
  - проверки: «HTTP 200»; «Exactly one notification added»; «Newest notification is LIMIT_80»
- [x] `PM-19-15` **15 — Уведомление 80% сохранено с верными значениями** — `GET /v1/notifications/{{limitNotif80Id}}` → 200 — ✅ PASS
  - зависит от: коллекции 01
  - внутри коллекции: сначала 1. 01 — Категории QA (по именам); 14. 14 — Появилось уведомление 80%
  - проверки: «HTTP 200»; «Threshold 80 notification snapshot»; «Budget URL is resolved»
- [x] `PM-19-16` **16 — T3: достижение 100% (50100/50000)** — `PUT /v1/transactions/{{limitTx3Id}}/category` → 200 — ✅ PASS
  - зависит от: коллекции 01
  - внутри коллекции: сначала 1. 01 — Категории QA (по именам)
  - записывает в env: `limitTx3Version`
  - проверки: «HTTP 200»; «Groceries spend is 50100 minor (100.2%)»
- [x] `PM-19-17` **17 — Появилось уведомление 100%** — `GET /v1/notifications?limit=100` → 200 — ✅ PASS
  - зависит от: коллекции 01
  - внутри коллекции: сначала 10. 10 — Базовое число уведомлений
  - записывает в env: `limitNotif100Id`
  - проверки: «HTTP 200»; «Second notification added exactly once»; «Newest notification is LIMIT_100»
- [x] `PM-19-18` **18 — Уведомление 100% сохранено с верными значениями** — `GET /v1/notifications/{{limitNotif100Id}}` → 200 — ✅ PASS
  - зависит от: коллекции 01
  - внутри коллекции: сначала 1. 01 — Категории QA (по именам); 17. 17 — Появилось уведомление 100%
  - проверки: «HTTP 200»; «Threshold 100 notification snapshot»
- [x] `PM-19-19` **19 — T4: превышение 100% не создаёт новое уведомление** — `PUT /v1/transactions/{{limitTx4Id}}/category` → 200 — ✅ PASS
  - зависит от: коллекции 01
  - внутри коллекции: сначала 1. 01 — Категории QA (по именам)
  - записывает в env: `limitTx4Version`
  - проверки: «HTTP 200»; «Groceries spend is 55100 minor (110.2%)»
- [x] `PM-19-20` **20 — Дублей после превышения 100% нет** — `GET /v1/notifications?limit=100` → 200 — ✅ PASS
  - зависит от: коллекции 01
  - внутри коллекции: сначала 10. 10 — Базовое число уведомлений
  - проверки: «HTTP 200»; «Still exactly two notifications for the scenario»
- [x] `PM-19-21` **21 — Перенос T3 в QA Transport** — `PUT /v1/transactions/{{limitTx3Id}}/category` → 200 — ✅ PASS
  - зависит от: коллекции 01
  - внутри коллекции: сначала 1. 01 — Категории QA (по именам)
  - записывает в env: `limitTx3Version`
  - проверки: «HTTP 200»; «Groceries dropped to 45100, Transport is 10000»
- [x] `PM-19-22` **22 — Перенос T4 в QA Transport** — `PUT /v1/transactions/{{limitTx4Id}}/category` → 200 — ✅ PASS
  - зависит от: коллекции 01
  - внутри коллекции: сначала 1. 01 — Категории QA (по именам)
  - записывает в env: `limitTx4Version`
  - проверки: «HTTP 200»; «Groceries dropped to 40100; Transport stays below 80%»
- [x] `PM-19-23` **23 — Перенос T2 в QA Transport (ниже 80%)** — `PUT /v1/transactions/{{limitTx2Id}}/category` → 200 — ✅ PASS
  - зависит от: коллекции 01
  - внутри коллекции: сначала 1. 01 — Категории QA (по именам)
  - записывает в env: `limitTx2Version`
  - проверки: «HTTP 200»; «Groceries back below 80%: 39800»
- [x] `PM-19-24` **24 — Смена категорий не создала уведомлений** — `GET /v1/notifications?limit=100` → 200 — ✅ PASS
  - зависит от: коллекции 01
  - внутри коллекции: сначала 10. 10 — Базовое число уведомлений
  - проверки: «HTTP 200»; «Un-crossing thresholds does not create notifications»
- [x] `PM-19-25` **25 — Дашборд после смены категорий** — `GET /v1/dashboard?month={{limitMonth}}` → 200 — ✅ PASS
  - зависит от: коллекции 01
  - внутри коллекции: сначала 1. 01 — Категории QA (по именам)
  - проверки: «HTTP 200»; «Dashboard totals follow category changes»
- [x] `PM-19-26` **26 — T5: повторное достижение 80% (45800/50000)** — `PUT /v1/transactions/{{limitTx5Id}}/category` → 200 — ✅ PASS
  - зависит от: коллекции 01
  - внутри коллекции: сначала 1. 01 — Категории QA (по именам)
  - записывает в env: `limitTx5Version`
  - проверки: «HTTP 200»; «Groceries spend is 45800 minor (91.6%)»
- [x] `PM-19-27` **27 — Повторное 80% не создало дубль** — `GET /v1/notifications?limit=100` → 200 — ✅ PASS
  - зависит от: коллекции 01
  - внутри коллекции: сначала 14. 14 — Появилось уведомление 80%; 10. 10 — Базовое число уведомлений
  - проверки: «HTTP 200»; «No duplicate LIMIT_80 for same category/month»
- [x] `PM-19-28` **28 — T6: повторное достижение 100% (75800/50000)** — `PUT /v1/transactions/{{limitTx6Id}}/category` → 200 — ✅ PASS
  - зависит от: коллекции 01
  - внутри коллекции: сначала 1. 01 — Категории QA (по именам)
  - записывает в env: `limitTx6Version`
  - проверки: «HTTP 200»; «Groceries spend is 75800 minor (151.6%)»
- [x] `PM-19-29` **29 — Повторное 100% не создало дубль** — `GET /v1/notifications?limit=100` → 200 — ✅ PASS
  - зависит от: коллекции 01
  - внутри коллекции: сначала 10. 10 — Базовое число уведомлений
  - проверки: «HTTP 200»; «Only two scenario notifications, no duplicates»
- [x] `PM-19-30` **30 — Финальный дашборд и инварианты** — `GET /v1/dashboard?month={{limitMonth}}` → 200 — ✅ PASS
  - зависит от: коллекции 01
  - внутри коллекции: сначала 1. 01 — Категории QA (по именам)
  - проверки: «HTTP 200»; «Final dashboard values are deterministic»; «Totals invariant»

### 20 — Автоматическая классификация операций

_Проверка автоматической классификации, которая выполняется при импорте операции из Same Bank (OperationClassifier + CategoryAssignmentService.automatic). Отдельного публичного endpoint для запуска классификации в проекте нет — предусмотренный способ запуска это POST /v1/sync/bank-connections/{connectionId}. Данные: месяц {{classificationMonth}} (2030-04). postman/sql/03_prepare_scenarios.sql создаёт правила MERCHANT_EQUALS/MCC_EQUALS/DESCRIPTION_CONTAINS и категорию QA Archived, которая деактивируется после создания правила. Сценарии: MATCHED по трём типам правил, NO_MATCH, CATEGORY_UNAVAILABLE, невалидные операции (отрицательная сумма, не-RUB), повторная синхронизация без дублей и без переклассификации, сохранение ручной категории при изменённом дубле (CHANGED_DUPLICATE) и пересчёт статистики бюджета._

**Зависит от коллекций:** 01.

- [x] `PM-20-01` **01 — Категории QA (по именам)** — `GET /v1/categories` → 200 — ✅ PASS
  - зависит от: коллекции 01
  - записывает в env: `classificationGroceriesId`, `classificationTransportId`
  - проверки: «HTTP 200»; «QA categories are available»
- [x] `PM-20-02` **02 — Same Bank: MERCHANT_EQUALS (QA Coffee)** — `POST /test/clients/{{sameBankClientId}}/users/{{externalUserId}}/transactions` → 200 — ✅ PASS
  - проверки: «HTTP 200»
- [x] `PM-20-03` **03 — Same Bank: MCC_EQUALS (5812)** — `POST /test/clients/{{sameBankClientId}}/users/{{externalUserId}}/transactions` → 200 — ✅ PASS
  - проверки: «HTTP 200»
- [x] `PM-20-04` **04 — Same Bank: DESCRIPTION_CONTAINS (qa-book)** — `POST /test/clients/{{sameBankClientId}}/users/{{externalUserId}}/transactions` → 200 — ✅ PASS
  - проверки: «HTTP 200»
- [x] `PM-20-05` **05 — Same Bank: операция без правила** — `POST /test/clients/{{sameBankClientId}}/users/{{externalUserId}}/transactions` → 200 — ✅ PASS
  - проверки: «HTTP 200»
- [x] `PM-20-06` **06 — Same Bank: правило на недоступную категорию** — `POST /test/clients/{{sameBankClientId}}/users/{{externalUserId}}/transactions` → 200 — ✅ PASS
  - проверки: «HTTP 200»
- [x] `PM-20-07` **07 — Same Bank: невалидная сумма** — `POST /test/clients/{{sameBankClientId}}/users/{{externalUserId}}/transactions` → 200 — ✅ PASS
  - проверки: «HTTP 200 (mock does not validate)»
- [x] `PM-20-08` **08 — Same Bank: невалидная валюта** — `POST /test/clients/{{sameBankClientId}}/users/{{externalUserId}}/transactions` → 200 — ✅ PASS
  - проверки: «HTTP 200 (mock does not validate)»
- [x] `PM-20-09` **09 — Синхронизация запускает автоклассификацию** — `POST /v1/sync/bank-connections/{{connectionId}}?month={{classificationMonth}}` → 200 — ✅ PASS
  - предусловия: SQL-набор данных: активная запись bank_connections (connectionId)
  - зависит от: коллекции 01
  - проверки: «HTTP 200»; «Five valid operations imported, two rejected by validator»; «Unavailable category is reported as classification failure»
- [x] `PM-20-10` **10 — Транзакции получили ожидаемые категории** — `GET /v1/transactions?month={{classificationMonth}}&limit=100` → 200 — ✅ PASS
  - зависит от: коллекции 01
  - внутри коллекции: сначала 1. 01 — Категории QA (по именам)
  - записывает в env: `classificationTx4Id`, `classificationTx4Version`, `classificationTx4Amount`
  - проверки: «HTTP 200»; «Five valid operations are stored»; «MERCHANT_EQUALS rule assigned QA Groceries»; «MCC_EQUALS rule assigned QA Transport»; «DESCRIPTION_CONTAINS rule assigned QA Groceries»; «No rule => uncategorized»; «Unavailable category => transaction stays uncategorized»; «Invalid operations are not imported»
- [x] `PM-20-11` **11 — Статистика бюджета пересчитана после автоклассификации** — `GET /v1/dashboard?month={{classificationMonth}}` → 200 — ✅ PASS
  - зависит от: коллекции 01
  - внутри коллекции: сначала 1. 01 — Категории QA (по именам)
  - проверки: «HTTP 200»; «Auto-classified spend is included in category statistics»; «Uncategorized spend contains only NO_MATCH and CATEGORY_UNAVAILABLE»
- [x] `PM-20-12` **12 — Повторная синхронизация не переклассифицирует** — `POST /v1/sync/bank-connections/{{connectionId}}?month={{classificationMonth}}` → 200 — ✅ PASS
  - предусловия: SQL-набор данных: активная запись bank_connections (connectionId)
  - зависит от: коллекции 01
  - проверки: «HTTP 200»; «Repeat sync imports nothing and does not classify again»
- [x] `PM-20-13` **13 — Ручное назначение категории операции без правила** — `PUT /v1/transactions/{{classificationTx4Id}}/category` → 200 — ✅ PASS
  - зависит от: коллекции 01
  - внутри коллекции: сначала 1. 01 — Категории QA (по именам); 10. 10 — Транзакции получили ожидаемые категории
  - записывает в env: `classificationTx4Version`
  - проверки: «HTTP 200»; «Manual category assigned»
- [x] `PM-20-14` **14 — Same Bank: изменённый дубль операции** — `POST /test/clients/{{sameBankClientId}}/users/{{externalUserId}}/transactions` → 200 — ✅ PASS
  - проверки: «HTTP 200»
- [x] `PM-20-15` **15 — Изменённый дубль не перезаписывает ручную категорию** — `POST /v1/sync/bank-connections/{{connectionId}}?month={{classificationMonth}}` → 200 — ✅ PASS
  - предусловия: SQL-набор данных: активная запись bank_connections (connectionId)
  - зависит от: коллекции 01
  - проверки: «HTTP 200»; «Changed duplicate is reported, not re-imported»
- [x] `PM-20-16` **16 — Ручная категория и сумма сохранены** — `GET /v1/transactions/{{classificationTx4Id}}` → 200 — ✅ PASS
  - зависит от: коллекции 01
  - внутри коллекции: сначала 1. 01 — Категории QA (по именам); 10. 10 — Транзакции получили ожидаемые категории
  - проверки: «HTTP 200»; «Manual classification survives repeated processing»
- [x] `PM-20-17` **17 — Дашборд учитывает ручное назначение** — `GET /v1/dashboard?month={{classificationMonth}}` → 200 — ✅ PASS
  - зависит от: коллекции 01
  - внутри коллекции: сначала 1. 01 — Категории QA (по именам)
  - проверки: «HTTP 200»; «Manual category shifts 3000 minor from uncategorized»

### 21 — GET /v1/transactions/{transactionId}/history

_Проверка истории изменения категорий (HistoryController + HistoryRepository): запись появляется только после ручной смены, фиксируются предыдущая и новая категории, дата изменения, инициатор, objectUrl; при отсутствии изменений история пуста; доступ ограничен владельцем. Данные: месяц {{historyMonth}} (2030-05), две операции qa-hist-1/qa-hist-2 создаются через Same Bank и синхронизируются коллекцией. История создаётся триггером change_transaction_category при PUT /v1/transactions/{id}/category. Проверяются оба endpoint: GET /v1/transactions/{transactionId}/history (список) и GET /v1/history/{eventId} (детали). Второй пользователь qa-other@example.com нужен для проверки изоляции._

**Зависит от коллекций:** 01.

- [x] `PM-21-01` **01 — Логин второго пользователя** — `POST /v1/auth/login` → 200 — ✅ PASS
  - записывает в env: `otherUserToken`
  - проверки: «HTTP 200»; «Second user token issued»
- [x] `PM-21-02` **02 — Текущий пользователь** — `GET /v1/auth/me` → 200 — ✅ PASS
  - зависит от: коллекции 01
  - записывает в env: `historyUserId`
  - проверки: «HTTP 200»; «User id is present»
- [x] `PM-21-03` **03 — Категории QA (по именам)** — `GET /v1/categories` → 200 — ✅ PASS
  - зависит от: коллекции 01
  - записывает в env: `historyGroceriesId`, `historyTransportId`
  - проверки: «HTTP 200»; «QA categories are available»
- [x] `PM-21-04` **04 — Same Bank: операция 1 без изменений** — `POST /test/clients/{{sameBankClientId}}/users/{{externalUserId}}/transactions` → 200 — ✅ PASS
  - проверки: «HTTP 200»
- [x] `PM-21-05` **05 — Same Bank: операция 2 без изменений** — `POST /test/clients/{{sameBankClientId}}/users/{{externalUserId}}/transactions` → 200 — ✅ PASS
  - проверки: «HTTP 200»
- [x] `PM-21-06` **06 — Синхронизировать операции 2030-05** — `POST /v1/sync/bank-connections/{{connectionId}}?month={{historyMonth}}` → 200 — ✅ PASS
  - предусловия: SQL-набор данных: активная запись bank_connections (connectionId)
  - зависит от: коллекции 01
  - проверки: «HTTP 200»; «Two operations imported»
- [x] `PM-21-07` **07 — Найти операции и сохранить id/version** — `GET /v1/transactions?month={{historyMonth}}&limit=100` → 200 — ✅ PASS
  - зависит от: коллекции 01
  - записывает в env: `historyTx1Id`, `historyTx1Version`, `historyTx2Id`
  - проверки: «HTTP 200»; «Prepared operations are present and uncategorized»
- [x] `PM-21-08` **08 — История операции 1 до изменений пуста** — `GET /v1/transactions/{{historyTx1Id}}/history` → 200 — ✅ PASS
  - зависит от: коллекции 01
  - внутри коллекции: сначала 7. 07 — Найти операции и сохранить id/version
  - проверки: «HTTP 200»; «No history before category changes»
- [x] `PM-21-09` **09 — Первая смена категории (QA Groceries)** — `PUT /v1/transactions/{{historyTx1Id}}/category` → 200 — ✅ PASS
  - зависит от: коллекции 01
  - внутри коллекции: сначала 3. 03 — Категории QA (по именам); 7. 07 — Найти операции и сохранить id/version
  - записывает в env: `historyRunStartedAt`, `historyTx1Version`
  - проверки: «HTTP 200»; «Category changed and version incremented»
- [x] `PM-21-10` **10 — После смены появилась запись истории** — `GET /v1/transactions/{{historyTx1Id}}/history` → 200 — ✅ PASS
  - зависит от: коллекции 01
  - внутри коллекции: сначала 9. 09 — Первая смена категории (QA Groceries); 7. 07 — Найти операции и сохранить id/version
  - записывает в env: `historyEvent1Id`
  - проверки: «HTTP 200»; «Exactly one history record exists»; «changedAt is a valid date within the run»
- [x] `PM-21-11` **11 — Детали первой записи: старая null, новая QA Groceries** — `GET /v1/history/{{historyEvent1Id}}` → 200 — ✅ PASS
  - зависит от: коллекции 01
  - внутри коллекции: сначала 10. 10 — После смены появилась запись истории; 7. 07 — Найти операции и сохранить id/version; 3. 03 — Категории QA (по именам); 2. 02 — Текущий пользователь
  - проверки: «HTTP 200»; «History detail contract and values»; «Object URL and initiator are correct»
- [x] `PM-21-12` **12 — Вторая смена категории (QA Transport)** — `PUT /v1/transactions/{{historyTx1Id}}/category` → 200 — ✅ PASS
  - зависит от: коллекции 01
  - внутри коллекции: сначала 3. 03 — Категории QA (по именам); 7. 07 — Найти операции и сохранить id/version
  - записывает в env: `historyTx1Version`
  - проверки: «HTTP 200»; «Second change applied»
- [x] `PM-21-13` **13 — История содержит две записи в обратном порядке** — `GET /v1/transactions/{{historyTx1Id}}/history` → 200 — ✅ PASS
  - зависит от: коллекции 01
  - внутри коллекции: сначала 10. 10 — После смены появилась запись истории; 7. 07 — Найти операции и сохранить id/version
  - записывает в env: `historyEvent2Id`
  - проверки: «HTTP 200»; «Two history records, newest first»
- [x] `PM-21-14` **14 — Детали второй записи: старая QA Groceries, новая QA Transport** — `GET /v1/history/{{historyEvent2Id}}` → 200 — ✅ PASS
  - зависит от: коллекции 01
  - внутри коллекции: сначала 3. 03 — Категории QA (по именам); 9. 09 — Первая смена категории (QA Groceries); 13. 13 — История содержит две записи в обратном порядке
  - проверки: «HTTP 200»; «Previous and new categories are correct»
- [x] `PM-21-15` **15 — Общий список истории содержит записи** — `GET /v1/history?limit=100` → 200 — ✅ PASS
  - зависит от: коллекции 01
  - внутри коллекции: сначала 10. 10 — После смены появилась запись истории; 13. 13 — История содержит две записи в обратном порядке
  - проверки: «HTTP 200»; «Global history includes both events»
- [x] `PM-21-16` **16 — История неизменённой операции пуста** — `GET /v1/transactions/{{historyTx2Id}}/history` → 200 — ✅ PASS
  - зависит от: коллекции 01
  - внутри коллекции: сначала 7. 07 — Найти операции и сохранить id/version
  - проверки: «HTTP 200»; «Unchanged transaction has no history»
- [x] `PM-21-17` **17 — Чужая история транзакции недоступна** — `GET /v1/transactions/{{historyTx1Id}}/history` → 404 — ✅ PASS
  - внутри коллекции: сначала 7. 07 — Найти операции и сохранить id/version; 1. 01 — Логин второго пользователя
  - проверки: «HTTP 404 for another user»; «Not found error contract»
- [x] `PM-21-18` **18 — Чужое событие истории недоступно** — `GET /v1/history/{{historyEvent1Id}}` → 404 — ✅ PASS
  - внутри коллекции: сначала 10. 10 — После смены появилась запись истории; 1. 01 — Логин второго пользователя
  - проверки: «HTTP 404 for another user»; «Not found error contract»
- [x] `PM-21-19` **19 — История транзакции без JWT** — `GET /v1/transactions/{{historyTx1Id}}/history` → 401 — ✅ PASS
  - внутри коллекции: сначала 7. 07 — Найти операции и сохранить id/version
  - проверки: «HTTP 401»; «Unauthorized error contract»
- [x] `PM-21-20` **20 — Несуществующая транзакция** — `GET /v1/transactions/00000000-0000-4000-8000-000000000888/history` → 404 — ✅ PASS
  - зависит от: коллекции 01
  - проверки: «HTTP 404»; «Not found error contract»
- [x] `PM-21-21` **21 — Некорректный UUID транзакции** — `GET /v1/transactions/not-a-uuid/history` → 400 — ✅ PASS
  - зависит от: коллекции 01
  - проверки: «HTTP 400»

### 22 — Same Notification Service (push)

_Проверка Same Notification Service и его интеграции с backend через реальные endpoint сервиса. Коллекция выполняется только при pushTestEnabled=true (флаг --push-test) и требует запущенный контейнер same-notification (docker compose) и backend с APP_PUSH_ENABLED=true. Что проверяется: GET /actuator/health; POST /v1/push-notifications — 202 ACCEPTED с deliveryRequestId, идемпотентность повторного запроса с тем же Idempotency-Key, 401 без Authorization, 503 + Retry-After для recipient, содержащего fail, 400 REJECTED для recipient, содержащего reject; GET /test/delivered — сохранение принятых доставок и отсутствие неуспешных. Дополнительно проверяется интеграция: PushWorker доставил fixture-уведомление 00000000-0000-4000-8000-000000000191 из postman/sql/03_prepare_scenarios.sql ровно один раз, повторный опрос не создаёт дубль, уведомление доступно через GET /v1/notifications/{id}. Для run/ci qa-run сам пересоздаёт same-notification перед подготовкой fixture, чтобы очистить in-memory /test/delivered; для команды test сервис должен быть уже чистым (см. postman/README.md). Без флага --push-test все запросы пропускаются (pm.execution.skipRequest), поэтому обычный прогон не зависит от push-профиля._

**Зависит от коллекций:** 01.

- [x] `PM-22-01` **01 — Same Notification Service доступен** — `GET /actuator/health` → 200 — ✅ PASS
  - проверки: «HTTP 200»; «Service is UP»
- [x] `PM-22-02` **02 — Валидный push принят (202 ACCEPTED)** — `POST /v1/push-notifications` → 202 — ✅ PASS
  - записывает в env: `pushDirectNotificationId`, `pushDirectIdempotencyKey`, `pushDirectDeliveryRequestId`
  - проверки: «HTTP 202»; «Accepted acknowledgement»
- [x] `PM-22-03` **03 — Повтор с тем же Idempotency-Key идемпотентен** — `POST /v1/push-notifications` → 202 — ✅ PASS
  - внутри коллекции: сначала 2. 02 — Валидный push принят (202 ACCEPTED)
  - проверки: «HTTP 202»; «Replay returns the same deliveryRequestId»
- [x] `PM-22-04` **04 — GET /test/delivered содержит принятую доставку** — `GET /test/delivered` → 200 — ✅ PASS
  - внутри коллекции: сначала 2. 02 — Валидный push принят (202 ACCEPTED)
  - проверки: «HTTP 200»; «Delivered list is an array»; «Accepted push is recorded»; «Recorded deliveries use the idempotent deliveryRequestId and recipient»
- [x] `PM-22-05` **05 — POST push без Authorization возвращает 401** — `POST /v1/push-notifications` → 401 — ✅ PASS
  - записывает в env: `pushUnauthorizedNotificationId`
  - проверки: «HTTP 401»
- [x] `PM-22-06` **06 — recipient fail возвращает 503 и Retry-After** — `POST /v1/push-notifications` → 503 — ✅ PASS
  - записывает в env: `pushFailNotificationId`, `pushFailIdempotencyKey`
  - проверки: «HTTP 503»; «Retry-After is 2 seconds»; «Service reports UNAVAILABLE»
- [x] `PM-22-07` **07 — recipient reject возвращает 400** — `POST /v1/push-notifications` → 400 — ✅ PASS
  - записывает в env: `pushRejectNotificationId`, `pushRejectIdempotencyKey`
  - проверки: «HTTP 400»; «Service reports REJECTED»
- [x] `PM-22-08` **08 — Неуспешные push не попали в /test/delivered** — `GET /test/delivered` → 200 — ✅ PASS
  - внутри коллекции: сначала 5. 05 — POST push без Authorization возвращает 401; 6. 06 — recipient fail возвращает 503 и Retry-After; 7. 07 — recipient reject возвращает 400
  - проверки: «HTTP 200»; «Unauthorized/failed/rejected pushes are not stored»; «No failed/rejected recipients are stored»
- [x] `PM-22-09` **09 — Ожидание обработки очереди push (3 с)** — `GET /test/delivered` → 200 — ✅ PASS
  - проверки: «HTTP 200»
- [x] `PM-22-10` **10 — Backend доставил fixture-уведомление в Same Notification Service** — `GET /test/delivered` → 200 — ✅ PASS
  - записывает в env: `pushFixtureDeliveryCount`, `pushFixtureDeliveryRequestId`
  - проверки: «HTTP 200»; «Fixture notification was delivered exactly once»; «Fixture delivery matches the push worker payload»
- [x] `PM-22-11` **11 — Ожидание второго опроса (2 с)** — `GET /test/delivered` → 200 — ✅ PASS
  - проверки: «HTTP 200»
- [x] `PM-22-12` **12 — Повторный опрос не создал новую доставку** — `GET /test/delivered` → 200 — ✅ PASS
  - внутри коллекции: сначала 10. 10 — Backend доставил fixture-уведомление в Same Notification Service
  - проверки: «HTTP 200»; «Accepted job is not claimed again»; «Fixture delivery id is stable»
- [x] `PM-22-13` **13 — Уведомление доступно через публичный API** — `GET /v1/notifications/{{pushFixtureNotificationId}}` → 200 — ✅ PASS
  - зависит от: коллекции 01
  - проверки: «HTTP 200»; «Notification persisted and readable»

### 23 — Планировщик синхронизации (controlled scheduler run)

_Проверка автоматической синхронизации SyncScheduler. У планировщика нет публичного HTTP-триггера, поэтому перед коллекцией qa-run сам пересоздаёт backend с SYNC_CRON=*/10 * * * * * (тик каждые 10 секунд) и возвращает исходный cron после прогона; ожидание тика делается детерминированно через QA-задержку Same Bank для отдельного пользователя ext-user-empty. Проверяется: автоматический импорт новой операции без вызова POST /v1/sync, отсутствие дублирования на следующем тике, недоступность Same Bank (HTTP 500) не импортирует операцию, восстановление синхронизации после снятия сбоя и сохранение результата импорта в транзакции. Без флага --scheduler-test все запросы пропускаются (pm.execution.skipRequest), поэтому обычный прогон не зависит от расписания. Запуск: см. postman/README.md. Сохранение записей transaction_sync_runs (sync_type=SCHEDULED, статусы) проверяется SQL/интеграционным тестом — публичного API для чтения запусков нет. Дополнительно проверяются QA-endpoint Same Bank: POST /test/faults с неверным mode (400), POST /test/faults и DELETE /test/faults без X-Service-Token (401), повторный DELETE /test/faults (200)._

**Зависит от коллекций:** 01.

- [x] `PM-23-01` **01 — Новая операция для автоматического импорта** — `POST /test/clients/{{sameBankClientId}}/users/{{externalUserId}}/transactions` → 200 — ✅ PASS
  - записывает в env: `schedMonth`, `schedOccurredAt`, `schedTag1`
  - проверки: «HTTP 200»
- [x] `PM-23-02` **02 — Включить задержку Same Bank для ожидания тика** — `POST /test/faults` → 200 — ✅ PASS
  - проверки: «HTTP 200»
- [x] `PM-23-03` **03 — Ожидание 12 секунд (тик планировщика)** — `GET /v1/clients/{{sameBankClientId}}/users/ext-user-empty/transactions?month={{schedMonth}}&limit=1` → 200 — ✅ PASS
  - внутри коллекции: сначала 1. 01 — Новая операция для автоматического импорта
  - проверки: «HTTP 200 after controlled delay»; «Dummy user has no operations»
- [x] `PM-23-04` **04 — Операция импортирована автоматически** — `GET /v1/transactions?month={{schedMonth}}&limit=100` → 200 — ✅ PASS
  - зависит от: коллекции 01
  - внутри коллекции: сначала 1. 01 — Новая операция для автоматического импорта
  - записывает в env: `schedMarker1Id`
  - проверки: «HTTP 200»; «Scheduler imported the new operation without manual sync»; «Imported operation exposes current DTO fields»
- [x] `PM-23-05` **05 — Включить задержку для второго тика** — `POST /test/faults` → 200 — ✅ PASS
  - проверки: «HTTP 200»
- [x] `PM-23-06` **06 — Ожидание второго тика** — `GET /v1/clients/{{sameBankClientId}}/users/ext-user-empty/transactions?month={{schedMonth}}&limit=1` → 200 — ✅ PASS
  - внутри коллекции: сначала 1. 01 — Новая операция для автоматического импорта
  - проверки: «HTTP 200 after controlled delay»
- [x] `PM-23-07` **07 — После второго тика операция всё ещё одна** — `GET /v1/transactions?month={{schedMonth}}&limit=100` → 200 — ✅ PASS
  - зависит от: коллекции 01
  - внутри коллекции: сначала 1. 01 — Новая операция для автоматического импорта; 4. 04 — Операция импортирована автоматически
  - проверки: «HTTP 200»; «Repeated scheduled sync is idempotent»; «Marker id is stable»
- [x] `PM-23-08` **08 — Смоделировать недоступность Same Bank (HTTP 500)** — `POST /test/faults` → 200 — ✅ PASS
  - проверки: «HTTP 200»
- [x] `PM-23-09` **09 — Новая операция во время сбоя** — `POST /test/clients/{{sameBankClientId}}/users/{{externalUserId}}/transactions` → 200 — ✅ PASS
  - внутри коллекции: сначала 1. 01 — Новая операция для автоматического импорта
  - записывает в env: `schedTag2`
  - проверки: «HTTP 200»
- [x] `PM-23-10` **10 — Включить задержку для тика во время сбоя** — `POST /test/faults` → 200 — ✅ PASS
  - проверки: «HTTP 200»
- [x] `PM-23-11` **11 — Ожидание тика при недоступном Same Bank** — `GET /v1/clients/{{sameBankClientId}}/users/ext-user-empty/transactions?month={{schedMonth}}&limit=1` → 200 — ✅ PASS
  - внутри коллекции: сначала 1. 01 — Новая операция для автоматического импорта
  - проверки: «HTTP 200 after controlled delay»
- [x] `PM-23-12` **12 — Операция не импортирована при HTTP 500** — `GET /v1/transactions?month={{schedMonth}}&limit=100` → 200 — ✅ PASS
  - зависит от: коллекции 01
  - внутри коллекции: сначала 9. 09 — Новая операция во время сбоя; 1. 01 — Новая операция для автоматического импорта
  - проверки: «HTTP 200»; «Scheduled sync did not import during Same Bank outage»
- [x] `PM-23-13` **13 — Снять сбой Same Bank** — `DELETE /test/faults` → 200 — ✅ PASS
  - проверки: «HTTP 200»
- [x] `PM-23-14` **14 — Включить задержку для восстановления** — `POST /test/faults` → 200 — ✅ PASS
  - проверки: «HTTP 200»
- [x] `PM-23-15` **15 — Ожидание тика восстановления** — `GET /v1/clients/{{sameBankClientId}}/users/ext-user-empty/transactions?month={{schedMonth}}&limit=1` → 200 — ✅ PASS
  - внутри коллекции: сначала 1. 01 — Новая операция для автоматического импорта
  - проверки: «HTTP 200 after controlled delay»
- [x] `PM-23-16` **16 — Синхронизация восстановилась после сбоя** — `GET /v1/transactions?month={{schedMonth}}&limit=100` → 200 — ✅ PASS
  - зависит от: коллекции 01
  - внутри коллекции: сначала 9. 09 — Новая операция во время сбоя; 1. 01 — Новая операция для автоматического импорта
  - записывает в env: `schedMarker2Id`
  - проверки: «HTTP 200»; «Scheduled sync recovered and imported the operation»; «First marker is still unique»
- [x] `PM-23-17` **17 — Результат импорта сохранён в транзакции** — `GET /v1/transactions/{{schedMarker2Id}}` → 200 — ✅ PASS
  - зависит от: коллекции 01
  - внутри коллекции: сначала 16. 16 — Синхронизация восстановилась после сбоя
  - проверки: «HTTP 200»; «Imported operation fields are persisted»
- [x] `PM-23-18` **18 — POST /test/faults: неверный mode отклоняется (400)** — `POST /test/faults` → 400 — ✅ PASS
  - проверки: «HTTP 400»
- [x] `PM-23-19` **19 — POST /test/faults: без сервисного токена (401)** — `POST /test/faults` → 401 — ✅ PASS
  - проверки: «HTTP 401»; «Missing service token is rejected»
- [x] `PM-23-20` **20 — DELETE /test/faults: без сервисного токена (401)** — `DELETE /test/faults` → 401 — ✅ PASS
  - проверки: «HTTP 401»; «Missing service token is rejected»
- [x] `PM-23-21` **21 — DELETE /test/faults: повторная очистка (200)** — `DELETE /test/faults` → 200 — ✅ PASS
  - проверки: «HTTP 200»

### 24 — POST /v1/auth/register

_Регистрация: нормализация email, BCrypt-невидимый пароль, стартовые категории, JWT, повторная регистрация и rate limiting._

- [x] `PM-24-01` **01 — Успешная регистрация** — `POST /v1/auth/register` → 201 — ✅ PASS
  - проверки: «HTTP 201»; «JWT response»; «No-store cache policy»; «Password and hash are not exposed»
- [x] `PM-24-02` **02 — Повторная регистрация с тем же email** — `POST /v1/auth/register` → 409 — ✅ PASS
  - проверки: «HTTP 409»; «EMAIL_ALREADY_EXISTS response»; «Password is not echoed»
- [x] `PM-24-03` **03 — Некорректный email** — `POST /v1/auth/register` → 400 — ✅ PASS
  - проверки: «HTTP 400»; «INVALID_REQUEST»
- [x] `PM-24-04` **04 — Пустой пароль** — `POST /v1/auth/register` → 400 — ✅ PASS
  - проверки: «HTTP 400»; «INVALID_REQUEST»
- [x] `PM-24-05` **05 — Слишком короткий пароль** — `POST /v1/auth/register` → 400 — ✅ PASS
  - проверки: «HTTP 400»; «INVALID_PASSWORD_LENGTH»
- [x] `PM-24-06` **06 — Попытка назначить себе роль** — `POST /v1/auth/register` → 400 — ✅ PASS
  - проверки: «HTTP 400»; «Privilege field rejected»
- [x] `PM-24-07` **07 — Регистрация с нормализуемым email** — `POST /v1/auth/register` → 201 — ✅ PASS
  - проверки: «HTTP 201»; «JWT returned»; «Password is not echoed»
- [x] `PM-24-08` **08 — Вход с нормализованным email** — `POST /v1/auth/login` → 200 — ✅ PASS
  - проверки: «HTTP 200»; «JWT returned»
- [x] `PM-24-09` **09 — Полученный JWT открывает /v1/auth/me** — `GET /v1/auth/me` → 200 — ✅ PASS
  - проверки: «HTTP 200»; «Authenticated user returned»
- [x] `PM-24-10` **10 — Защищённые стартовые категории доступны** — `GET /v1/categories` → 200 — ✅ PASS
  - проверки: «HTTP 200»; «Starter categories created exactly once»
- [x] `PM-24-11` **11 — Повторная регистрация в другом регистре** — `POST /v1/auth/register` → 409 — ✅ PASS
  - проверки: «HTTP 409»; «Case-insensitive duplicate rejected»
- [x] `PM-24-12` **12 — Лимит регистрации: шестая попытка возвращает 429** — `POST /v1/auth/register` → 429 — ✅ PASS
  - проверки: «HTTP 429»; «Rate limit error and Retry-After»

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
| Прогон | Коллекции запускаются строго по возрастанию числового префикса (00 → 24), состояние передаётся через exported environment | Все 25 коллекций отработали; token/goalId/budgetId доступны следующим шагам | raw/*.json, junit/*.xml |  |
| Отчёт | Сгенерированы report.html, junit.xml, summary.md, result.json | Отчёт открывается локально, JUnit валиден, сводка добавлена в GitHub Step Summary | postman-newman-report (14 дней) |  |
| Очистка | `docker compose down -v` выполняется всегда | Контейнеры и volume удалены, раннер чистый | — |  |

> Прогон `qa-art` выполнен локально (`npm run qa`), а не через GitHub Actions, поэтому статусы CI-этапов не заполняются.

## 7. Переменные Postman Environment

Переменные задаются в `FinanceApp_Local.postman_environment.json`; при автоматическом прогоне подставляются в рабочую копию окружения. Вручную заполнять нужно только те, что помечены «да».

| Переменная | По умолчанию | Чем заполняется | Примечание | Ручной ввод |
|---|---|---|---|---|
| `baseUrl` | http://localhost:8080 | CI / --base-url | Базовый URL backend | нет |
| `sameBankBaseUrl` | http://localhost:8081 | CI / --same-bank-url | Базовый URL эмулятора Same Bank | нет |
| `sameBankClientId` | finance-backend | — |  | нет |
| `rateLimitClientIp` | 203.0.113.250 | — |  | нет |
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
| `qaMonth` | 2030-01 | — |  | нет |
| `notificationMonth` | 2030-02 | — |  | нет |
| `limitMonth` | 2030-03 | — |  | нет |
| `classificationMonth` | 2030-04 | — |  | нет |
| `historyMonth` | 2030-05 | — |  | нет |
| `emptyMonth` | 2019-01 | — |  | нет |
| `otherUserLogin` | qa-other@example.com | — |  | нет |
| `otherUserToken` | (пусто) | — |  | да |
| `invalidConnectionId` | (пусто) | — |  | да |
| `notificationFixture80Id` | 00000000-0000-4000-8000-000000000181 | — |  | нет |
| `notificationFixture100Id` | 00000000-0000-4000-8000-000000000182 | — |  | нет |
| `notificationFixtureTransportId` | 00000000-0000-4000-8000-000000000183 | — |  | нет |
| `pushFixtureNotificationId` | 00000000-0000-4000-8000-000000000191 | — |  | нет |
| `sameNotificationBaseUrl` | http://localhost:8082 | — |  | нет |
| `sameNotificationToken` | dev-notification-token-123 | — |  | нет |
| `pushTestEnabled` | false | — |  | нет |
| `schedulerTestEnabled` | false | — |  | нет |

## 8. Журнал ручного прогона

Заполнено автоматически из прогона `qa-art`. Для ручной приёмки можно править статусы и комментарии; повторная генерация с `--results` перезапишет таблицу.

| ID | Шаг | Ожидаемый код | Факт. код | Статус | Комментарий / дефект |
|---|---|---|---|---|---|
| PM-00-01 | 01 — Backend health | 200 | 200 | PASS |  |
| PM-00-02 | 02 — Same Bank health | 200 | 200 | PASS |  |
| PM-01-01 | 01 — Успешный вход | 200 | 200 | PASS |  |
| PM-01-02 | 02 — Неверный пароль | 401 | 401 | PASS |  |
| PM-01-03 | 03 — Пустой login | 400 | 400 | PASS |  |
| PM-01-04 | 04 — Login в верхнем регистре | 200 | 200 | PASS |  |
| PM-01-05 | 05 — Rate limit: неудачная попытка 1 из 5 | 401 | 401 | PASS |  |
| PM-01-06 | 06 — Rate limit: неудачная попытка 2 из 5 | 401 | 401 | PASS |  |
| PM-01-07 | 07 — Rate limit: неудачная попытка 3 из 5 | 401 | 401 | PASS |  |
| PM-01-08 | 08 — Rate limit: неудачная попытка 4 из 5 | 401 | 401 | PASS |  |
| PM-01-09 | 09 — Rate limit: неудачная попытка 5 из 5 | 401 | 401 | PASS |  |
| PM-01-10 | 10 — Rate limit: шестая попытка возвращает 429 | 429 | 429 | PASS |  |
| PM-02-01 | 01 — Текущий пользователь | 200 | 200 | PASS |  |
| PM-02-02 | 02 — Без токена | 401 | 401 | PASS |  |
| PM-02-03 | 03 — Поддельный JWT | 401 | 401 | PASS |  |
| PM-02-04 | 04 — Basic вместо Bearer | 401 | 401 | PASS |  |
| PM-03-01 | 01 — Список категорий | 200 | 200 | PASS |  |
| PM-03-02 | 02 — Без токена | 401 | 401 | PASS |  |
| PM-03-03 | 03 — Некорректный JWT | 401 | 401 | PASS |  |
| PM-03-04 | 04 — Bearer в нижнем регистре | 200 | 200 | PASS |  |
| PM-04-01 | 01 — Создать цель | 201 | 201 | PASS |  |
| PM-04-02 | 02 — Нулевая targetMinor | 400 | 400 | PASS |  |
| PM-04-03 | 03 — Пропущен deadline | 400 | 400 | PASS |  |
| PM-04-04 | 04 — Прошедший deadline | 422 | 422 | PASS |  |
| PM-04-05 | 05 — Без Idempotency-Key | 400 | 400 | PASS |  |
| PM-04-06 | 06 — Повтор с тем же ключом | 201 | 201 | PASS |  |
| PM-04-07 | 07 — Тот же ключ с другим телом | 409 | 409 | PASS |  |
| PM-05-01 | 01 — Список целей — массив GoalView | 200 | 200 | PASS |  |
| PM-05-02 | 02 — Создать цель для списка A | 201 | 201 | PASS |  |
| PM-05-03 | 03 — Создать цель для списка B | 201 | 201 | PASS |  |
| PM-05-04 | 04 — Создать цель для списка C | 201 | 201 | PASS |  |
| PM-05-05 | 05 — Все созданные цели присутствуют | 200 | 200 | PASS |  |
| PM-05-06 | 06 — Пополнить цель C до ACHIEVED | 201 | 201 | PASS |  |
| PM-05-07 | 07 — Список отражает ACHIEVED | 200 | 200 | PASS |  |
| PM-05-08 | 08 — Без JWT | 401 | 401 | PASS |  |
| PM-06-01 | 01 — Получить созданную цель | 200 | 200 | PASS |  |
| PM-06-02 | 02 — Несуществующая цель | 404 | 404 | PASS |  |
| PM-06-03 | 03 — Некорректный UUID | 400 | 400 | PASS |  |
| PM-06-04 | 04 — Без токена | 401 | 401 | PASS |  |
| PM-07-01 | 01 — Малое пополнение | 201 | 201 | PASS |  |
| PM-07-02 | 02 — Повтор с тем же Idempotency-Key | 201 | 201 | PASS |  |
| PM-07-03 | 03 — Некорректная сумма | 400 | 400 | PASS |  |
| PM-07-04 | 04 — Пополнение больше остатка | 422 | 422 | PASS |  |
| PM-07-05 | 05 — Довести цель до выполнения | 201 | 201 | PASS |  |
| PM-07-06 | 06 — Пополнение завершённой цели | 422 | 422 | PASS |  |
| PM-07-07 | 07 — Отдельная цель для последовательных взносов | 201 | 201 | PASS |  |
| PM-07-08 | 08 — Первый взнос 100 из 1000 | 201 | 201 | PASS |  |
| PM-07-09 | 09 — Второй взнос 200 (накоплено 300) | 201 | 201 | PASS |  |
| PM-07-10 | 10 — Третий взнос 300 (накоплено 600) | 201 | 201 | PASS |  |
| PM-07-11 | 11 — Повтор Idempotency-Key с другим телом | 409 | 409 | PASS |  |
| PM-07-12 | 12 — Нулевая сумма на активной цели | 400 | 400 | PASS |  |
| PM-07-13 | 13 — Отрицательная сумма | 400 | 400 | PASS |  |
| PM-07-14 | 14 — Логин второго пользователя | 200 | 200 | PASS |  |
| PM-07-15 | 15 — Пополнение чужой цели запрещено | 404 | 404 | PASS |  |
| PM-07-16 | 16 — Чужой запрос не изменил цель | 200 | 200 | PASS |  |
| PM-08-01 | 01 — Запустить синхронизацию | 200 | 200 | PASS |  |
| PM-08-02 | 02 — Неверный формат месяца | 400 | 400 | PASS |  |
| PM-08-03 | 03 — Подключение не найдено | 404 | 404 | PASS |  |
| PM-08-04 | 04 — Повторная синхронизация | 200 | 200 | PASS |  |
| PM-08-05 | 05 — Зафиксировать состояние транзакции до сбоя | 200 | 200 | PASS |  |
| PM-08-06 | 06 — Включить QA-сбой Same Bank HTTP 500 | 200 | 200 | PASS |  |
| PM-08-07 | 07 — Синхронизация при HTTP 500 завершается FAILED | 200 | 200 | PASS |  |
| PM-08-08 | 08 — Снять QA-сбой Same Bank | 200 | 200 | PASS |  |
| PM-08-09 | 09 — Ранее сохранённая транзакция не повреждена | 200 | 200 | PASS |  |
| PM-08-10 | 10 — Восстановление синхронизации после сбоя | 200 | 200 | PASS |  |
| PM-08-11 | 11 — Частичная ошибка: подключение с невалидными операциями | 200 | 200 | PASS |  |
| PM-08-12 | 12 — Данные после частичной ошибки не повреждены | 200 | 200 | PASS |  |
| PM-08-13 | 13 — Повторная частичная синхронизация без дублей | 200 | 200 | PASS |  |
| PM-09-01 | 01 — Транзакции за месяц | 200 | 200 | PASS |  |
| PM-09-02 | 02 — Следующая страница по курсору | 200 | 200 | PASS |  |
| PM-09-03 | 03 — Граница limit=100 | 200 | 200 | PASS |  |
| PM-09-04 | 04 — limit=101 отклоняется | 400 | 400 | PASS |  |
| PM-09-05 | 05 — limit=0 отклоняется | 400 | 400 | PASS |  |
| PM-09-06 | 06 — Некорректный cursor | 400 | 400 | PASS |  |
| PM-10-01 | 01 — Получить транзакцию | 200 | 200 | PASS |  |
| PM-10-02 | 02 — Несуществующий UUID | 404 | 404 | PASS |  |
| PM-10-03 | 03 — Некорректный UUID | 400 | 400 | PASS |  |
| PM-10-04 | 04 — Без токена | 401 | 401 | PASS |  |
| PM-11-01 | 01 — Изменить категорию | 200 | 200 | PASS |  |
| PM-11-02 | 02 — Старая версия | 409 | 409 | PASS |  |
| PM-11-03 | 03 — Отрицательная версия | 400 | 400 | PASS |  |
| PM-11-04 | 04 — Транзакция не найдена | 404 | 404 | PASS |  |
| PM-11-05 | 05 — Несуществующая категория | 422 | 422 | PASS |  |
| PM-11-06 | 06 — Повторное назначение той же категории | 200 | 200 | PASS |  |
| PM-11-07 | 07 — Дашборд до смены категории | 200 | 200 | PASS |  |
| PM-11-08 | 08 — Изменить категорию на другую | 200 | 200 | PASS |  |
| PM-11-09 | 09 — Расходы по категориям пересчитаны | 200 | 200 | PASS |  |
| PM-11-10 | 10 — Появилась запись в истории изменений | 200 | 200 | PASS |  |
| PM-11-11 | 11 — Старая и новая категории в истории | 200 | 200 | PASS |  |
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
| PM-17-01 | 01 — Дашборд выделенного месяца (базовая структура) | 200 | 200 | PASS |  |
| PM-17-02 | 02 — Некорректный месяц | 400 | 400 | PASS |  |
| PM-17-03 | 03 — Same Bank: расход A (100.00) | 200 | 200 | PASS |  |
| PM-17-04 | 04 — Same Bank: расход B (250.50) | 200 | 200 | PASS |  |
| PM-17-05 | 05 — Same Bank: крупный расход C (1234.56) | 200 | 200 | PASS |  |
| PM-17-06 | 06 — Same Bank: доход (не входит в расходы) | 200 | 200 | PASS |  |
| PM-17-07 | 07 — Same Bank: PENDING-расход (не входит в расходы) | 200 | 200 | PASS |  |
| PM-17-08 | 08 — Синхронизировать выделенный месяц | 200 | 200 | PASS |  |
| PM-17-09 | 09 — Найти созданные операции | 200 | 200 | PASS |  |
| PM-17-10 | 10 — Дашборд после импорта: числовые значения | 200 | 200 | PASS |  |
| PM-17-11 | 11 — Ручная смена категории операции A | 200 | 200 | PASS |  |
| PM-17-12 | 12 — Дашборд после смены категории | 200 | 200 | PASS |  |
| PM-17-13 | 13 — Дашборд за месяц без операций | 200 | 200 | PASS |  |
| PM-17-14 | 14 — Дашборд без JWT | 401 | 401 | PASS |  |
| PM-18-01 | 01 — Логин второго пользователя (для проверок изоляции) | 200 | 200 | PASS |  |
| PM-18-02 | 02 — Список уведомлений основного пользователя | 200 | 200 | PASS |  |
| PM-18-03 | 03 — Уведомление по идентификатору (структура и значения) | 200 | 200 | PASS |  |
| PM-18-04 | 04 — Первая страница пагинации (limit=2) | 200 | 200 | PASS |  |
| PM-18-05 | 05 — Вторая страница пагинации | 200 | 200 | PASS |  |
| PM-18-06 | 06 — Пустой список уведомлений другого пользователя | 200 | 200 | PASS |  |
| PM-18-07 | 07 — Чужое уведомление недоступно | 404 | 404 | PASS |  |
| PM-18-08 | 08 — Список уведомлений без JWT | 401 | 401 | PASS |  |
| PM-18-09 | 09 — Несуществующее уведомление | 404 | 404 | PASS |  |
| PM-19-01 | 01 — Категории QA (по именам) | 200 | 200 | PASS |  |
| PM-19-02 | 02 — Same Bank: расход T1 398.00 | 200 | 200 | PASS |  |
| PM-19-03 | 03 — Same Bank: расход T2 3.00 | 200 | 200 | PASS |  |
| PM-19-04 | 04 — Same Bank: расход T3 100.00 | 200 | 200 | PASS |  |
| PM-19-05 | 05 — Same Bank: расход T4 50.00 | 200 | 200 | PASS |  |
| PM-19-06 | 06 — Same Bank: расход T5 60.00 | 200 | 200 | PASS |  |
| PM-19-07 | 07 — Same Bank: расход T6 300.00 | 200 | 200 | PASS |  |
| PM-19-08 | 08 — Синхронизировать расходы 2030-03 | 200 | 200 | PASS |  |
| PM-19-09 | 09 — Найти шесть расходов и сохранить версии | 200 | 200 | PASS |  |
| PM-19-10 | 10 — Базовое число уведомлений | 200 | 200 | PASS |  |
| PM-19-11 | 11 — T1: расходы ниже 80% (39800/50000) | 200 | 200 | PASS |  |
| PM-19-12 | 12 — Уведомлений нет после 79.6% | 200 | 200 | PASS |  |
| PM-19-13 | 13 — T2: достижение 80% (40100/50000) | 200 | 200 | PASS |  |
| PM-19-14 | 14 — Появилось уведомление 80% | 200 | 200 | PASS |  |
| PM-19-15 | 15 — Уведомление 80% сохранено с верными значениями | 200 | 200 | PASS |  |
| PM-19-16 | 16 — T3: достижение 100% (50100/50000) | 200 | 200 | PASS |  |
| PM-19-17 | 17 — Появилось уведомление 100% | 200 | 200 | PASS |  |
| PM-19-18 | 18 — Уведомление 100% сохранено с верными значениями | 200 | 200 | PASS |  |
| PM-19-19 | 19 — T4: превышение 100% не создаёт новое уведомление | 200 | 200 | PASS |  |
| PM-19-20 | 20 — Дублей после превышения 100% нет | 200 | 200 | PASS |  |
| PM-19-21 | 21 — Перенос T3 в QA Transport | 200 | 200 | PASS |  |
| PM-19-22 | 22 — Перенос T4 в QA Transport | 200 | 200 | PASS |  |
| PM-19-23 | 23 — Перенос T2 в QA Transport (ниже 80%) | 200 | 200 | PASS |  |
| PM-19-24 | 24 — Смена категорий не создала уведомлений | 200 | 200 | PASS |  |
| PM-19-25 | 25 — Дашборд после смены категорий | 200 | 200 | PASS |  |
| PM-19-26 | 26 — T5: повторное достижение 80% (45800/50000) | 200 | 200 | PASS |  |
| PM-19-27 | 27 — Повторное 80% не создало дубль | 200 | 200 | PASS |  |
| PM-19-28 | 28 — T6: повторное достижение 100% (75800/50000) | 200 | 200 | PASS |  |
| PM-19-29 | 29 — Повторное 100% не создало дубль | 200 | 200 | PASS |  |
| PM-19-30 | 30 — Финальный дашборд и инварианты | 200 | 200 | PASS |  |
| PM-20-01 | 01 — Категории QA (по именам) | 200 | 200 | PASS |  |
| PM-20-02 | 02 — Same Bank: MERCHANT_EQUALS (QA Coffee) | 200 | 200 | PASS |  |
| PM-20-03 | 03 — Same Bank: MCC_EQUALS (5812) | 200 | 200 | PASS |  |
| PM-20-04 | 04 — Same Bank: DESCRIPTION_CONTAINS (qa-book) | 200 | 200 | PASS |  |
| PM-20-05 | 05 — Same Bank: операция без правила | 200 | 200 | PASS |  |
| PM-20-06 | 06 — Same Bank: правило на недоступную категорию | 200 | 200 | PASS |  |
| PM-20-07 | 07 — Same Bank: невалидная сумма | 200 | 200 | PASS |  |
| PM-20-08 | 08 — Same Bank: невалидная валюта | 200 | 200 | PASS |  |
| PM-20-09 | 09 — Синхронизация запускает автоклассификацию | 200 | 200 | PASS |  |
| PM-20-10 | 10 — Транзакции получили ожидаемые категории | 200 | 200 | PASS |  |
| PM-20-11 | 11 — Статистика бюджета пересчитана после автоклассификации | 200 | 200 | PASS |  |
| PM-20-12 | 12 — Повторная синхронизация не переклассифицирует | 200 | 200 | PASS |  |
| PM-20-13 | 13 — Ручное назначение категории операции без правила | 200 | 200 | PASS |  |
| PM-20-14 | 14 — Same Bank: изменённый дубль операции | 200 | 200 | PASS |  |
| PM-20-15 | 15 — Изменённый дубль не перезаписывает ручную категорию | 200 | 200 | PASS |  |
| PM-20-16 | 16 — Ручная категория и сумма сохранены | 200 | 200 | PASS |  |
| PM-20-17 | 17 — Дашборд учитывает ручное назначение | 200 | 200 | PASS |  |
| PM-21-01 | 01 — Логин второго пользователя | 200 | 200 | PASS |  |
| PM-21-02 | 02 — Текущий пользователь | 200 | 200 | PASS |  |
| PM-21-03 | 03 — Категории QA (по именам) | 200 | 200 | PASS |  |
| PM-21-04 | 04 — Same Bank: операция 1 без изменений | 200 | 200 | PASS |  |
| PM-21-05 | 05 — Same Bank: операция 2 без изменений | 200 | 200 | PASS |  |
| PM-21-06 | 06 — Синхронизировать операции 2030-05 | 200 | 200 | PASS |  |
| PM-21-07 | 07 — Найти операции и сохранить id/version | 200 | 200 | PASS |  |
| PM-21-08 | 08 — История операции 1 до изменений пуста | 200 | 200 | PASS |  |
| PM-21-09 | 09 — Первая смена категории (QA Groceries) | 200 | 200 | PASS |  |
| PM-21-10 | 10 — После смены появилась запись истории | 200 | 200 | PASS |  |
| PM-21-11 | 11 — Детали первой записи: старая null, новая QA Groceries | 200 | 200 | PASS |  |
| PM-21-12 | 12 — Вторая смена категории (QA Transport) | 200 | 200 | PASS |  |
| PM-21-13 | 13 — История содержит две записи в обратном порядке | 200 | 200 | PASS |  |
| PM-21-14 | 14 — Детали второй записи: старая QA Groceries, новая QA Transport | 200 | 200 | PASS |  |
| PM-21-15 | 15 — Общий список истории содержит записи | 200 | 200 | PASS |  |
| PM-21-16 | 16 — История неизменённой операции пуста | 200 | 200 | PASS |  |
| PM-21-17 | 17 — Чужая история транзакции недоступна | 404 | 404 | PASS |  |
| PM-21-18 | 18 — Чужое событие истории недоступно | 404 | 404 | PASS |  |
| PM-21-19 | 19 — История транзакции без JWT | 401 | 401 | PASS |  |
| PM-21-20 | 20 — Несуществующая транзакция | 404 | 404 | PASS |  |
| PM-21-21 | 21 — Некорректный UUID транзакции | 400 | 400 | PASS |  |
| PM-22-01 | 01 — Same Notification Service доступен | 200 | 200 | PASS |  |
| PM-22-02 | 02 — Валидный push принят (202 ACCEPTED) | 202 | 202 | PASS |  |
| PM-22-03 | 03 — Повтор с тем же Idempotency-Key идемпотентен | 202 | 202 | PASS |  |
| PM-22-04 | 04 — GET /test/delivered содержит принятую доставку | 200 | 200 | PASS |  |
| PM-22-05 | 05 — POST push без Authorization возвращает 401 | 401 | 401 | PASS |  |
| PM-22-06 | 06 — recipient fail возвращает 503 и Retry-After | 503 | 503 | PASS |  |
| PM-22-07 | 07 — recipient reject возвращает 400 | 400 | 400 | PASS |  |
| PM-22-08 | 08 — Неуспешные push не попали в /test/delivered | 200 | 200 | PASS |  |
| PM-22-09 | 09 — Ожидание обработки очереди push (3 с) | 200 | 200 | PASS |  |
| PM-22-10 | 10 — Backend доставил fixture-уведомление в Same Notification Service | 200 | 200 | PASS |  |
| PM-22-11 | 11 — Ожидание второго опроса (2 с) | 200 | 200 | PASS |  |
| PM-22-12 | 12 — Повторный опрос не создал новую доставку | 200 | 200 | PASS |  |
| PM-22-13 | 13 — Уведомление доступно через публичный API | 200 | 200 | PASS |  |
| PM-23-01 | 01 — Новая операция для автоматического импорта | 200 | 200 | PASS |  |
| PM-23-02 | 02 — Включить задержку Same Bank для ожидания тика | 200 | 200 | PASS |  |
| PM-23-03 | 03 — Ожидание 12 секунд (тик планировщика) | 200 | 200 | PASS |  |
| PM-23-04 | 04 — Операция импортирована автоматически | 200 | 200 | PASS |  |
| PM-23-05 | 05 — Включить задержку для второго тика | 200 | 200 | PASS |  |
| PM-23-06 | 06 — Ожидание второго тика | 200 | 200 | PASS |  |
| PM-23-07 | 07 — После второго тика операция всё ещё одна | 200 | 200 | PASS |  |
| PM-23-08 | 08 — Смоделировать недоступность Same Bank (HTTP 500) | 200 | 200 | PASS |  |
| PM-23-09 | 09 — Новая операция во время сбоя | 200 | 200 | PASS |  |
| PM-23-10 | 10 — Включить задержку для тика во время сбоя | 200 | 200 | PASS |  |
| PM-23-11 | 11 — Ожидание тика при недоступном Same Bank | 200 | 200 | PASS |  |
| PM-23-12 | 12 — Операция не импортирована при HTTP 500 | 200 | 200 | PASS |  |
| PM-23-13 | 13 — Снять сбой Same Bank | 200 | 200 | PASS |  |
| PM-23-14 | 14 — Включить задержку для восстановления | 200 | 200 | PASS |  |
| PM-23-15 | 15 — Ожидание тика восстановления | 200 | 200 | PASS |  |
| PM-23-16 | 16 — Синхронизация восстановилась после сбоя | 200 | 200 | PASS |  |
| PM-23-17 | 17 — Результат импорта сохранён в транзакции | 200 | 200 | PASS |  |
| PM-23-18 | 18 — POST /test/faults: неверный mode отклоняется (400) | 400 | 400 | PASS |  |
| PM-23-19 | 19 — POST /test/faults: без сервисного токена (401) | 401 | 401 | PASS |  |
| PM-23-20 | 20 — DELETE /test/faults: без сервисного токена (401) | 401 | 401 | PASS |  |
| PM-23-21 | 21 — DELETE /test/faults: повторная очистка (200) | 200 | 200 | PASS |  |
| PM-24-01 | 01 — Успешная регистрация | 201 | 201 | PASS |  |
| PM-24-02 | 02 — Повторная регистрация с тем же email | 409 | 409 | PASS |  |
| PM-24-03 | 03 — Некорректный email | 400 | 400 | PASS |  |
| PM-24-04 | 04 — Пустой пароль | 400 | 400 | PASS |  |
| PM-24-05 | 05 — Слишком короткий пароль | 400 | 400 | PASS |  |
| PM-24-06 | 06 — Попытка назначить себе роль | 400 | 400 | PASS |  |
| PM-24-07 | 07 — Регистрация с нормализуемым email | 201 | 201 | PASS |  |
| PM-24-08 | 08 — Вход с нормализованным email | 200 | 200 | PASS |  |
| PM-24-09 | 09 — Полученный JWT открывает /v1/auth/me | 200 | 200 | PASS |  |
| PM-24-10 | 10 — Защищённые стартовые категории доступны | 200 | 200 | PASS |  |
| PM-24-11 | 11 — Повторная регистрация в другом регистре | 409 | 409 | PASS |  |
| PM-24-12 | 12 — Лимит регистрации: шестая попытка возвращает 429 | 429 | 429 | PASS |  |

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

- Все коллекции выполнены в порядке номеров `00 → 24` без пропусков.
- Нет упавших проверок и запросов в `report.html` / `report.md` (кроме явно пропущенных).
- `junit.xml` не содержит `failure`/`error`; артефакт отчёта приложен к запуску CI.
- `connectionId`, `token`, `goalId`, `transactionId`, `budgetId` заполнены автоматически — руками не вводятся.
- При падении заведён дефект с ID шага и ссылкой на прогон.

---

_Артефакт сгенерирован из `postman/collections`. Перегенерация: `cd postman && npm run checklist`._

