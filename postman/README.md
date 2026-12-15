# Системное API-тестирование Very Smart Budget (Postman + Newman)

Комплект системных тестов Backend: Postman-коллекции, окружение, SQL-подготовка данных,
Newman-прогон и отчёты. Коллекции построены по фактическому коду контроллеров и DTO,
а не по `api-contract/openapi.yaml` (он в этой ветке расходится с реализацией).

- Backend: `http://localhost:8080`
- Same Bank (эмулятор внешнего банка): `http://localhost:8081`
- PostgreSQL: внутри Docker-сети; с хоста — `localhost:5433`
- Same Notification Service: `same-notification` в Docker Compose, `http://localhost:8082`

## 1. Состав комплекта

```
postman/
├── collections/                        # 24 коллекции, порядок задаётся числовым префиксом
├── FinanceApp_Local.postman_environment.json
├── mocks/same-notification-mock.mjs    # QA-заглушка Same Notification Service (опционально)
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
- запущенный стек: `postgres`, `same-bank`, `same-notification`, `backend`;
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
| `sameNotificationBaseUrl` | `http://localhost:8082` — Same Notification Service |
| `sameNotificationToken` | Bearer-токен сервиса; qa-run берёт `APP_PUSH_TOKEN` из `.env` |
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

- Полный прогон: `node scripts/qa-run.mjs run --reset --push-test --scheduler-test`
  (или `npm run qa -- --reset`; обе включают коллекции 22 и 23).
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
| 22 | `22_push_service` | 13 | реальный Same Notification Service: health, `POST /v1/push-notifications` (202/401/503+`Retry-After`/400, идемпотентность), `GET /test/delivered`, доставка fixture PushWorker и отсутствие дублей, доступность уведомления через API. Только с `--push-test` |
| 23 | `23_sync_scheduler` | 21 | планировщик: автоматический импорт без ручного sync, идемпотентность на следующем тике, HTTP 500 внешнего API, восстановление, сохранение результата импорта; явные проверки `POST/DELETE /test/faults` (400/401/200). Только с `--scheduler-test` (qa-run сам включает `SYNC_CRON=*/10` на время коллекции) |

Всего: **24 коллекции, 194 выполняемых запроса, 365 проверок** без коллекций 22/23.
Полный прогон с `--push-test --scheduler-test` (как в CI и `npm run ci`) —
**228 запросов и 426 проверок**.
Коллекции 22 и 23 пропускаются без флагов `--push-test`/`--scheduler-test`
(`pm.execution.skipRequest`); `npm run qa` и `npm run ci` включают их автоматически.
Workflow `Postman E2E` также передаёт оба флага, поэтому 18, 19, 22 и 23 не пропускаются.
qa-run сам готовит окружение для этих проверок: сбрасывает same-notification перед
push-тестами и переключает backend на быстрый cron на время коллекции 23, возвращая
исходное значение `SYNC_CRON` после прогона (см. разделы 8–9).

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
- 22 требует запущенный `same-notification` (в compose push включён по умолчанию); 23 —
  backend, запущенный через docker compose (qa-run сам переключает его на быстрый cron).

`*` — коллекции 22/23 пропускаются без соответствующего флага.

## 7. Команды Newman

Установка зависимостей и полный прогон:

```powershell
cd postman
npm install
node scripts/qa-run.mjs run --reset --push-test --scheduler-test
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

Коллекция работает с реальным Same Notification Service из `docker-compose.yml` (порт 8082,
токен `APP_PUSH_TOKEN`). Backend в compose уже запускается с `APP_PUSH_ENABLED=true` и
`APP_PUSH_BASE_URL=http://same-notification:8082`; отдельный push-профиль и QA-заглушка
не нужны. Для `run`/`ci` qa-run сам пересоздаёт контейнер same-notification перед
подготовкой fixture, чтобы `/test/delivered` был чистым:

```powershell
cd postman
node scripts/qa-run.mjs run --only 01,22 --push-test --reset
# или npm run qa:push
```

Команда `test --push-test` не пересоздаёт сервис (dataset уже подготовлен) — для
повторяемого push-прогона используйте `run` или `ci`.

Проверяются:

- `GET /actuator/health` сервиса;
- `POST /v1/push-notifications`: `202 ACCEPTED` с `deliveryRequestId`, повтор с тем же
  `Idempotency-Key`, `401` без Authorization, `503` + `Retry-After: 2` для recipient с `fail`,
  `400` `REJECTED` для recipient с `reject`;
- `GET /test/delivered`: принятая доставка сохранена, неуспешные запросы не сохранены;
- интеграция с Backend: PushWorker доставил fixture-уведомление `…0191` ровно один раз,
  повторный опрос не создаёт дубль, уведомление доступно через `GET /v1/notifications/{id}`.

URL и токен сервиса в Postman — переменные `sameNotificationBaseUrl` и
`sameNotificationToken`; `qa-run.mjs` подставляет URL из `QA_SAME_NOTIFICATION_URL`
(если задан) и токен из `APP_PUSH_TOKEN` в `.env`.

Сценарии **429, 500, таймаут, исчерпание попыток и отсутствие получателя** управляются
фоновым `PushWorker`, у которого нет endpoint запуска, а состояние `notification_outbox`
наружу не отдаётся. Они покрыты JUnit-тестом:

```powershell
cd backend
..\gradlew.bat test --tests org.example.notification.PushWorkerTest
```

`PushWorkerTest` (20 тестов) проверяет ACCEPTED, HTTP 500/429/503 + `Retry-After`, таймаут и
прерывание запроса, `INVALID_ACK` (включая невалидный JSON, неверный статус, пустой и слишком
длинный `deliveryRequestId`), `NO_RECIPIENT`, пустую очередь, лимит пакета 20 и прекращение
повторов при `MAX_ATTEMPTS`. Отключение push —
`@ConditionalOnProperty(name = "app.push.enabled", havingValue = "true")`; при выключенном
флаге бин `PushWorker` не создаётся и outbox не обрабатывается. QA-заглушка
`postman/mocks/same-notification-mock.mjs` остаётся опциональной для локальных экспериментов.

Полная проверка backend, same-bank и same-notification (unit + integration + JaCoCo-отчёты
+ блокирующая проверка порогов):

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
в skipped при обычном `test`. Для всех трёх модулей действуют единые пороги JaCoCo —
**instruction, branch, line, method, class не ниже 80%**, `failOnViolation = true`;
проверка входит в `check` и блокирует сборку. Покрытие backend считается по объединённым
`test.exec` + `integrationTest.exec`. Актуально: backend — 173 unit + 63 integration-теста,
same-bank — 29 тестов, same-notification — 10 тестов (всего 275); фактическое покрытие
100% по всем пяти счётчикам во всех модулях.

## 9. Планировщик (коллекция 23)

У `SyncScheduler` нет публичного HTTP-триггера, поэтому используется контролируемый
запуск: перед коллекцией 23 qa-run сам пересоздаёт backend из docker compose с
`SYNC_CRON=*/10 * * * * *`, а после прогона возвращает исходное значение `SYNC_CRON`
(из окружения или `.env`, по умолчанию `0 0 * * * *`). Ожидание тика выполняется через
QA-задержку Same Bank для отдельного пользователя `ext-user-empty`.

```powershell
cd postman
node scripts/qa-run.mjs run --only 01,23 --scheduler-test --reset
# или npm run qa:scheduler
```

Ручной запуск backend с `SYNC_CRON` и `docker compose up --force-recreate` больше не
требуется. Если backend запущен не через docker compose, qa-run предупредит и
предположит, что быстрый cron уже настроен.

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
| QA-инъекция сбоев Same Bank (`POST /test/faults`) | 08 (HTTP 500), 23 (задержка/500, валидация 400/401, повторный DELETE) | добавлена в эмулятор как тестовая инфраструктура; без неё сценарии ошибок не воспроизводимы |
| Same Notification Service (`same-notification`) | 22 | обязателен для 22; в compose поднимается как зависимость backend |
| Push-enabled профиль Backend | 22 | обычный профиль пропускает 22; в compose push включён по умолчанию |
| Backend в docker compose (для 23) | 23 | qa-run сам переключает `SYNC_CRON=*/10` на время коллекции и возвращает исходный cron; если backend запущен не через compose, задайте `SYNC_CRON=*/10` вручную |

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

- Дата: 2026-12-15
- Ветка: `feature/notif-test`
- Команда: `node scripts/qa-run.mjs run --reset --push-test --scheduler-test --out reports/ci`
- Результат: **24 коллекции, 228 запросов, 426 проверок, 0 падений**
- Коллекции 18, 19 (уведомления), 22 (push) и 23 (планировщик) выполнены, пропусков нет.
- Отчёт: `postman/reports/ci/report.html` (`report.md`, `junit.xml`, `summary.md`, `raw/`).
- Проверка кода возврата: прогон с недоступным `baseUrl` завершился кодом `1`,
  при этом `report.html` / `junit.xml` / `summary.md` всё равно сформированы.

Найденных дефектов Backend при прогоне нет. Отмечены контрактные особенности, учтённые
в тестах: 422 для недоступной категории возвращает `code=VALIDATION_FAILED` (а не
`BUSINESS_RULE_VIOLATION`); у планировщика и push-очереди нет наблюдаемого HTTP-состояния.
