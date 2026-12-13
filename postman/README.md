# Системное API-тестирование Very Smart Budget (Postman + Newman)

Комплект системных тестов Backend: Postman-коллекции, окружение, SQL-подготовка данных,
Newman-прогон и отчёты. Коллекции построены по фактическому коду контроллеров и DTO,
а не по `api-contract/openapi.yaml` (он в этой ветке расходится с реализацией).

- Backend: `http://localhost:8080`
- Same Bank (эмулятор внешнего банка): `http://localhost:8081`
- PostgreSQL: внутри Docker-сети; с хоста — `localhost:5433`
- Same Notification Service: в проекте отсутствует, для push-тестов используется QA-заглушка
  `postman/mocks/same-notification-mock.mjs`

## 1. Состав комплекта

```
postman/
├── collections/                        # 24 коллекции, порядок задаётся числовым префиксом
├── FinanceApp_Local.postman_environment.json
├── mocks/same-notification-mock.mjs    # QA-заглушка Same Notification Service
├── scripts/
│   ├── qa-run.mjs                      # dataset + newman + report
│   ├── check-collections.mjs           # статическая проверка скриптов
│   └── lib/                            # отчёты, чек-лист, валидация скриптов
├── sql/
│   ├── 00_prepare_dataset.sql          # пользователь, категории, bank connection
│   ├── 01_verify_dataset.sql           # проверка предусловий
│   ├── 02_reset_qa_data.sql            # сброс бюджетов и QA-целей (--reset)
│   └── 03_prepare_scenarios.sql        # данные для коллекций 17–23
├── reports/                            # результаты прогонов (HTML/JUnit/Markdown/raw)
├── 01_RUN_SYSTEM.md                    # запуск стека и подготовка окружения
├── 02_TEST_DATA_SETUP.md               # ручная SQL-подготовка
└── 03_AUTOMATION.md                    # устройство автоматизации
```

## 2. Требования

- Docker Desktop (Linux engine) и Docker Compose;
- Node.js ≥ 20 (проверено на Node 26);
- установленный `newman` (`npm install` в каталоге `postman/`);
- запущенный стек: `postgres`, `same-bank`, `backend`;
- bootstrap-пользователь (`APP_BOOTSTRAP_ENABLED=true`, `SPRING_PROFILES_ACTIVE=local`).

Полная инструкция по `.env`, JWT и запуску — в [01_RUN_SYSTEM.md](01_RUN_SYSTEM.md).

## 3. Переменные Postman Environment

Базовые (заданы в `FinanceApp_Local.postman_environment.json`):

| Переменная | Назначение |
|---|---|
| `baseUrl` | адрес Backend |
| `sameBankBaseUrl` | адрес Same Bank |
| `login`, `loginUpper`, `password` | учётные данные bootstrap-пользователя |
| `token` | JWT основного пользователя (записывает коллекция 01) |
| `otherUserLogin` | второй QA-пользователь `qa-other@example.com` (изоляция доступа) |
| `otherUserToken` | JWT второго пользователя (записывают 18, 21 и 07) |
| `connectionId` | активное подключение Same Bank (подставляет qa-run или вручную) |
| `invalidConnectionId` | подключение `ext-user-invalid` для частичной ошибки (подставляет qa-run) |
| `externalUserId` | внешний пользователь Same Bank (`ext-user-1`) |
| `sameBankToken` | `X-Service-Token` Same Bank |
| `month` | текущий UTC-месяц (устанавливают коллекции 09, 11, 15, 16) |
| `qaMonth` | `2030-01` — изолированный месяц дашборда |
| `notificationMonth` | `2030-02` — read-фикстуры уведомлений |
| `limitMonth` | `2030-03` — лимиты бюджета и уведомления 80/100 |
| `classificationMonth` | `2030-04` — автоклассификация |
| `historyMonth` | `2030-05` — история категорий |
| `emptyMonth` | `2019-01` — месяц без операций |
| `notificationFixture80Id` | `…0181` — фикстура уведомления 80% |
| `notificationFixture100Id` | `…0182` — фикстура уведомления 100% |
| `notificationFixtureTransportId` | `…0183` — фикстура уведомления QA Transport |
| `pushFixtureNotificationId` | `…0191` — fixture push-уведомления |
| `pushMockBaseUrl` | `http://localhost:9099` — QA-заглушка push |
| `pushMockToken` | `qa-push-token` — токен заглушки |
| `pushTestEnabled` | `false` по умолчанию; `true` включает коллекцию 22 |
| `schedulerTestEnabled` | `false` по умолчанию; `true` включает коллекцию 23 |
| `goalId`, `contributionId`, `budgetId`, `budgetVersion`, `transactionId`, `transactionVersion`, `firstCategoryId`, `secondCategoryId` | состояние, передаваемое между коллекциями |
| `sameBankCursor`, `sameBankFirstIds`, `syncRunId`, `bankOperationAt` | служебные переменные Same Bank/синхронизации |

Переменные, которые скрипты создают во время прогона (`dashboard*`, `list*`, `assign*`,
`limit*`, `classification*`, `history*`, `sched*`, `seq*`), задавать вручную не нужно.

## 4. Тестовые данные

### 4.1. Автоматическая подготовка

`node scripts/qa-run.mjs run` выполняет:

1. `02_reset_qa_data.sql` — только при `--reset` (удаляет бюджеты пользователя и QA-цели);
2. `00_prepare_dataset.sql` — bootstrap-пользователь, две EXPENSE-категории, bank connection;
3. `03_prepare_scenarios.sql` — изолированные месяцы 2030-01…2030-07, второй пользователь,
   правила классификации, бюджеты, фикстуры уведомлений/push, подключение `ext-user-invalid`;
4. `01_verify_dataset.sql` — контроль предусловий.

`03_prepare_scenarios.sql` идемпотентен: перед каждым прогоном удаляет только операции
с внешними id `qa-*`, уведомления и бюджеты выделенных месяцев. Поэтому повторный прогон
даёт те же числовые ожидания.

### 4.2. Почему выделенные месяцы 2030-01…2030-07

Демо-операции Same Bank создаются на текущий месяц. Выделенные месяцы не пересекаются
с ними, поэтому дашборд, лимиты, классификация и история проверяются на детерминированных
числах (`2030-01`: 158506 minor, `2030-03`: 91100 minor и т. д.). Партиции транзакций
создаются Backend автоматически при импорте.

### 4.3. Почему часть данных создаётся SQL

В этой ветке нет публичного API для:

- создания/активации категорий (`GET /v1/categories` — только чтение);
- правил автоклассификации (`transaction_classification_rules`);
- создания банковского подключения (`bank_connections`);
- настройки `notification_recipients`;
- fixture-уведомлений для read-сценариев.

Это зафиксированные предусловия, а не обход бизнес-логики. Все проверяемые изменения
(цели, взносы, синхронизация, бюджеты, смена категорий, уведомления) выполняются
через реальные HTTP-endpoint.

### 4.4. Второй пользователь

`qa-other@example.com` создаётся копированием BCrypt-хэша QA-пользователя (тот же пароль).
Он нужен только для проверок изоляции доступа: чужие уведомления, история, цели.
Своих операций/целей у него нет.

### 4.5. Повторный запуск

- Полный прогон: `node scripts/qa-run.mjs run --reset`.
- Без `--reset` коллекция 12 упадёт на существующем бюджете текущего месяца, а 07 — на
  завершённой цели. Это ожидаемое ограничение исходного комплекта, а не дефект Backend.
- Коллекции 17–21 требуют, чтобы `03_prepare_scenarios.sql` был выполнен; qa-run делает
  это автоматически. При ручном запуске в Postman выполните SQL и заполните `connectionId`.

## 5. Коллекции

| № | Файл | Запросов | Назначение и ключевые проверки |
|---:|---|---:|---|
| 00 | `00_health_check` | 2 | health Backend и Same Bank |
| 01 | `01_auth_login` | 4 | логин, неверные данные, регистр email, JWT |
| 02 | `02_auth_me` | 4 | JWT, `/v1/auth/me`, отсутствие/порча токена |
| 03 | `03_categories_list` | 4 | категории, 401, регистр `Bearer`; сохраняет id категорий |
| 04 | `04_goals_create` | 4 | создание цели, валидация суммы/валюты/даты |
| 05 | `05_goals_list` | 13 | список, фильтры статусов, неизвестный статус, cursor; **новое:** следующая страница без дублей, разные статусы (ACTIVE/COMPLETED) |
| 06 | `06_goals_get` | 4 | получение цели, 404, чужой id |
| 07 | `07_goals_contributions` | 16 | взнос, идемпотентность, лимит остатка, завершение; **новое:** отрицательная/нулевая сумма, повтор ключа с другим телом, серия взносов с `progressPercent`/`remainingAmount`, доступ к чужой цели |
| 08 | `08_sync_bank_connection` | 13 | успешная синхронизация, формат месяца, 404, дедупликация; **новое:** HTTP 500 внешнего API, сохранность данных, восстановление, частичная ошибка (3 валидные + 4 невалидные), повтор без дублей |
| 09 | `09_transactions_list` | 4 | транзакции за месяц, фильтр типа, cursor |
| 10 | `10_transactions_get` | 4 | транзакция по id, 404/400/401 |
| 11 | `11_transactions_assign_category` | 11 | смена категории, version-conflict; **новое:** несуществующая категория (422), повтор той же категории (no-op), смена на другую, фактический пересчёт расходов по дашборду, запись в истории |
| 12 | `12_budgets_create` | 4 | создание бюджета, идемпотентность, конфликт ключа |
| 13 | `13_budgets_get` | 4 | получение бюджета, 404, 401 |
| 14 | `14_budgets_update` | 4 | обновление, конфликт версии, доли, блокировка месяца |
| 15 | `15_same_bank_list_transactions` | 4 | Same Bank: пагинация, месяц, service token |
| 16 | `16_same_bank_upsert_transaction` | 4 | Same Bank: upsert, повтор, проверка через GET, 401 |
| 17 | `17_dashboard` | 14 | структура дашборда, месяц/валюта, `totalSpent = categories + uncategorized`, топ расходов, месяц без операций, изменение показателей после смены категории; точные дельты 158506/10000 minor |
| 18 | `18_notifications` | 9 | список и детали уведомлений, структура и точные значения фикстур, пагинация, пустой список второго пользователя, изоляция, 401/404 |
| 19 | `19_budget_limit_notifications` | 30 | пороги 80%/100%: ниже 80, ровно 80, 100, превышение, повторное достижение без дублей, смена категории и пересчёт дашборда, сохранение снапшота в БД (через GET) |
| 20 | `20_auto_classification` | 17 | MERCHANT_EQUALS, MCC_EQUALS, DESCRIPTION_CONTAINS, NO_MATCH, CATEGORY_UNAVAILABLE, невалидные операции, повторная синхронизация, сохранение ручной категории при CHANGED_DUPLICATE, статистика бюджета |
| 21 | `21_category_history` | 21 | история до/после смены, старая/новая категории, дата, инициатор, objectUrl, пустая история, изоляция, 401/404/400 |
| 22 | `22_push_service` | 6 | push через QA-заглушку: успешная доставка 202 ACCEPTED, Idempotency-Key = notificationId, payload, отсутствие повторной доставки, доступность уведомления через API. Только с `--push-test` |
| 23 | `23_sync_scheduler` | 17 | планировщик: автоматический импорт без ручного sync, идемпотентность на следующем тике, HTTP 500 внешнего API, восстановление, сохранение результата импорта. Только с `--scheduler-test` и `SYNC_CRON=*/10 * * * * *` |

Всего: **24 коллекции, 194 выполняемых запроса, 365 проверок** в обычном профиле.
Коллекции 22 и 23 в обычном профиле пропускаются (`pm.execution.skipRequest`) и
запускаются отдельно (см. разделы 8–9).

## 6. Порядок запуска

Строго по возрастанию числового префикса. Зависимости:

```
00 → 01 → 02 → 03 → 04 → 05 → 06 → 07 → 08 → 09 → 10 → 11 → 12 → 13 → 14 → 15 → 16
   → 17 → 18 → 19 → 20 → 21 → 22* → 23*
```

- 01 сохраняет `token`; 03 — `firstCategoryId`/`secondCategoryId`.
- 04 создаёт `goalId`; 07 его завершает (для повтора нужен новый 04).
- 08 требует `connectionId` и доступный Same Bank; 09/10 заполняют `transactionId`.
- 12 создаёт бюджет текущего месяца; 13/14 работают с `budgetId`/`budgetVersion`.
- 17–21 самодостаточны после `03_prepare_scenarios.sql`; 18/21/07 сами логинят второго
  пользователя.
- 22 требует push-профиль и запущенную заглушку; 23 — быстрый cron.

`*` — коллекции 22/23 пропускаются без соответствующего флага.

## 7. Команды Newman

Установка зависимостей и полный прогон:

```powershell
cd postman
npm install
node scripts/qa-run.mjs run --reset
# эквивалент: npm run qa -- --reset
```

Только часть коллекций:

```powershell
node scripts/qa-run.mjs run --only 01,03,17 --reset
node scripts/qa-run.mjs test --only 01,17 --connection-id <uuid>
node scripts/qa-run.mjs list
```

Прямой newman (нужны заполненные `token`/`connectionId` в окружении):

```powershell
npx newman run collections/17_dashboard.postman_collection.json `
  -e FinanceApp_Local.postman_environment.json
```

Статическая проверка скриптов коллекций:

```powershell
node scripts/check-collections.mjs
# или npm run check:collections
```

## 8. Push-тесты (коллекция 22)

Требуются: QA-заглушка, push-enabled Backend и fixture из `03_prepare_scenarios.sql`.

```powershell
# 1. Заглушка Same Notification Service (отдельный терминал)
cd postman
node mocks/same-notification-mock.mjs

# 2. Подготовить fixture (push ещё выключен)
node scripts/qa-run.mjs dataset

# 3. Перезапустить Backend с push-профилем (из корня репозитория)
$env:APP_PUSH_BASE_URL='http://host.docker.internal:9099'
$env:APP_PUSH_TOKEN='qa-push-token'
docker compose -f docker-compose.yml -f docker-compose.push.yml up -d --force-recreate backend

# 4. Прогнать коллекцию 22
cd postman
node scripts/qa-run.mjs test --only 01,22 --push-test --connection-id <connectionId>

# 5. Вернуть обычный профиль
docker compose -f docker-compose.yml up -d --force-recreate backend
```

Проверяется успешная доставка и обработка очереди. Сценарии **429, 500, таймаут,
исчерпание попыток и отсутствие получателя** невозможно надежно воспроизвести через
публичный HTTP API: `PushWorker` — фоновый планировщик, у него нет endpoint запуска,
а состояние `notification_outbox` наружу не отдаётся. Эти сценарии покрыты JUnit-тестом:

```powershell
cd backend
..\gradlew.bat test --tests org.example.notification.PushWorkerTest
```

`PushWorkerTest` (7 тестов) проверяет ACCEPTED, HTTP 500/429 + `Retry-After`, таймаут,
`INVALID_ACK`, `NO_RECIPIENT` и прекращение повторов при `MAX_ATTEMPTS`. Отключение push —
`@ConditionalOnProperty(name = "app.push.enabled", havingValue = "true")`; при выключенном
флаге бин `PushWorker` не создаётся и outbox не обрабатывается.

Полная проверка Backend и Same Bank (unit + integration + JaCoCo-отчёты):

```powershell
cd very-smart-budget
./gradlew coverage
```

`BudgetFlowIntegrationTest` и остальные интеграционные тесты по умолчанию поднимают
PostgreSQL через Testcontainers, поэтому переменные `BUDGET_TEST_DB_*` не обязательны —
нужен только запущенный Docker (он и так нужен для стека). Для демонстрации на стенде с
готовой БД можно задать `BUDGET_TEST_DB_URL`/`BUDGET_TEST_DB_USER`/`BUDGET_TEST_DB_PASSWORD`:
тогда контейнер не создаётся и тест использует внешнюю БД. Это должна быть **отдельная
тестовая БД** (например, `budget_test_*`), доступная с хоста: тесты создают случайных
пользователей и временно меняют схему, поэтому не направляйте их на рабочую БД демо-стенда.

Тест помечен `@Tag("integration")`, выполняется задачей `integrationTest` и не попадает
в skipped при обычном `test`. Порог покрытия больше не блокирует сборку: `coverage`
строит JaCoCo-отчёты, но не падает при недостижении заданного процента.

## 9. Планировщик (коллекция 23)

У `SyncScheduler` нет публичного HTTP-триггера, поэтому используется контролируемый
запуск: Backend перезапускается с cron каждые 10 секунд, а ожидание тика делается
через QA-задержку Same Bank для отдельного пользователя `ext-user-empty`.

```powershell
# 1. Backend с быстрым расписанием (из корня репозитория)
$env:SYNC_CRON='*/10 * * * * *'
docker compose -f docker-compose.yml up -d --force-recreate backend

# 2. Прогон (подготовит dataset и запустит 01 + 23)
cd postman
node scripts/qa-run.mjs run --only 01,23 --scheduler-test --reset

# 3. Вернуть обычный cron
docker compose -f docker-compose.yml up -d --force-recreate backend
```

Проверяется автоматический импорт новой операции без вызова `POST /v1/sync`, отсутствие
дублей на следующем тике, недоступность Same Bank (HTTP 500) и восстановление после снятия
сбоя. Статусы `transaction_sync_runs` (`sync_type=SCHEDULED`) через API не читаются —
их можно проверить SQL:

```sql
SELECT sync_type, sync_status, started_at, records_inserted, records_invalid
FROM transaction_sync_runs
WHERE user_id = (SELECT id FROM users WHERE lower(email) = 'admin@example.com')
ORDER BY started_at DESC
LIMIT 10;
```

## 10. Отчёты

`qa-run.mjs` создаёт в `postman/reports/run-<timestamp>/`:

| Файл | Содержание |
|---|---|
| `report.html` | самодостаточный HTML-отчёт (сводка, коллекции, проверки, ошибки) |
| `junit.xml`, `junit/*.xml` | JUnit для CI |
| `report.md`, `summary.md` | Markdown-сводка |
| `result.json` | полный результат newman |
| `raw/*.json` | сырые ответы по коллекциям |
| `environment.json` | окружение прогона (с `token`, `connectionId`) |
| `manifest.json` | состав прогона |

Чек-лист для ручной приёмки: `QA art/Postman_Checklist.md` (генерируется
`node scripts/qa-run.mjs checklist --results <run-dir>`).

## 11. Внешние зависимости

| Зависимость | Зачем | Что делать без неё |
|---|---|---|
| PostgreSQL + Flyway | все API-тесты | обязательна |
| Same Bank (`same-bank`) | коллекции 08, 15, 16, 17, 19, 20, 21, 23 | обязательна для этих коллекций |
| QA-инъекция сбоев Same Bank (`POST /test/faults`) | 08 (HTTP 500), 23 (задержка/500) | добавлена в эмулятор как тестовая инфраструктура; без неё сценарии ошибок не воспроизводимы |
| QA-заглушка Same Notification Service | 22 | без неё коллекция пропускается |
| Push-enabled профиль Backend | 22 | обычный профиль пропускает 22 |
| `SYNC_CRON=*/10` | 23 | обычный cron пропускает 23 |

Важно: `POST/DELETE /test/faults` — это QA-only endpoint эмулятора Same Bank, защищённые
тем же `X-Service-Token`. Они не входят в контракт реального банка и не используются
Backend в production.

## 12. Известные ограничения

1. **Same Bank timeout** не воспроизводится через публичный HTTP: у `RestClient` Backend
   не настроен read-timeout, запрос дождётся ответа. Нужен интеграционный тест с
   управляемой задержкой/обрывом или явная настройка таймаута в Backend.
2. **Параллельная синхронизация (409)** не проверяется последовательным Postman-прогоном;
   нужны два одновременных запроса или интеграционный тест.
3. **Push 429/500/timeout/exhaustion** — см. раздел 8; покрыто JUnit-тестом `PushWorkerTest`.
4. **Отключённый push** проверяется конфигурацией (`app.push.enabled=false` → нет бина),
   а не HTTP-запросом.
5. **Состояние outbox и `transaction_sync_runs`** не отдаётся API; проверяется SQL или
   интеграционными тестами.
6. **Нет API** для категорий (создание/деактивация), правил классификации, банковских
   подключений и создания уведомлений — используются SQL-предусловия.
7. **Уведомление «чужого» пользователя** проверяется только на чтение; создать чужое
   уведомление через API нельзя.
8. **История и уведомления**: лимит страницы — 100; пагинация проверяется на малом наборе.
9. **Валюта дашборда** захардкожена `RUB`; сценарии с другими валютами не применимы.
10. **Повторный прогон без `--reset`** ожидаемо падает на бюджете текущего месяца и
    завершённой цели — это ограничение набора данных, а не Backend.
11. Коллекции 22/23 не входят в обычный PASS-счёт: они пропускаются без флагов и
    запускаются отдельными профилями.

## 13. Последний прогон

- Дата: 2026-12-13
- Ветка: `feature/goals-test`, commit `7cb26d3`
- Команда: `node scripts/qa-run.mjs run --reset --db-mode docker`
- Результат: **24 коллекции, 194 запроса, 365 проверок, 0 падений** (32.0 с)
- Коллекции 22 и 23 в обычном профиле пропущены (0 запросов).
- Отдельно: коллекция 22 — 6 запросов / 11 проверок, PASS; коллекция 23 — 17 запросов /
  24 проверки, PASS; `PushWorkerTest` — 7 тестов, PASS.
- Отчёт: `postman/reports/run-2026-12-13_09-35-43/report.html`.

Найденных дефектов Backend при прогоне нет. Отмечены контрактные особенности, учтённые
в тестах: 422 для недоступной категории возвращает `code=VALIDATION_FAILED` (а не
`BUSINESS_RULE_VIOLATION`); у планировщика и push-очереди нет наблюдаемого HTTP-состояния.
