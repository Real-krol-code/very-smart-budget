# Нагрузочное тестирование very-smart-budget (Gatling)

## 1. Назначение и место в QA-стратегии

Этот модуль — отдельный уровень **Performance Testing**. Он не заменяет и не
смешивается с:

- unit-тестами backend (`test`);
- интеграционными тестами на Testcontainers (`integrationTest`);
- системными Postman/Newman-коллекциями (`postman/`);
- проверкой `/actuator/health`.

Gatling запускает реальные HTTP-запросы к бизнес-маршрутам backend: логин и JWT,
категории, транзакции, бюджеты, цели, дашборд и уведомления. Модуль измеряет
пропускную способность, задержки и корректность ответов под конкурентной
нагрузкой и помогает искать узкие места приложения и PostgreSQL.

Модуль не включён в `check`/`build` и не является обязательным gate для каждого
PR. Нагрузочные прогоны запускаются отдельно, вручную или по расписанию, на
выделенном не-production окружении.

**В проекте нет утверждённых latency-SLO.** Поэтому симуляции не завершаются с
ошибкой из-за произвольного порога p95/p99. Gatling лишь собирает метрики.
Единственная встроенная проверка — настраиваемый процент неуспешных запросов
(`PERF_MAX_FAILED_PERCENT`), то есть контроль корректности, а не SLA. Baseline и
предложение порогов — отдельный шаг после первых измерений (раздел 15).

## 2. Аудит `develop` и расхождения контракта с кодом

Перед реализацией изучены: `settings.gradle`, корневой `build.gradle`,
`backend/build.gradle`, `docker-compose.yml`, `backend/src/main/resources/application.yml`,
Java-контроллеры и DTO (`auth`, `budget`, `finance`, `notification`, `common`),
`docs/api/client-api.openapi.yaml`, `docs/api/contracts.md`, Postman-коллекции и
SQL-подготовка данных, конфигурация безопасности/JWT, миграции Flyway,
`.github/workflows/`.

Фактическая реализация контроллеров важнее OpenAPI. Ниже — расхождения,
обнаруженные до написания тестов; симуляции используют **фактический код**.

| Область | Документ/OpenAPI | Фактический код (`develop`) | Что использует Gatling |
|---|---|---|---|
| `POST /v1/auth/login` | `login`, `password` → `accessToken`, `tokenType`, `expiresInSeconds` | Совпадает; дополнительно `Cache-Control: no-store` | Фактический JSON, затем `Authorization: Bearer <accessToken>` |
| `GET /v1/transactions` | Только `month`, `cursor`, `limit` (max 100); элемент похож на `Transaction` (`amountMinor`, `direction`, `category`) | Есть также `categoryId` и `type` (`INCOME/EXPENSE/TRANSFER`); `limit` 1..200; элемент — `TransactionView` (`amount`, `type`, `categoryId`, `categoryName`, `status`, `merchantName`, `classificationMethod`, …), страница `{items, nextCursor, limit}` | Только фактические параметры и поля |
| `GET /v1/goals` | Массив `Goal` | `GoalPage {items, nextCursor}`, параметры `status`, `cursor`, `limit` 1..200 | `{items, nextCursor}` |
| `POST /v1/goals` | Требует `Idempotency-Key`; поля `targetMinor`, `deadline` | Заголовок не читается и идемпотентность создания не реализована; тело `{name, description, targetAmount, currency, targetDate}`; `Idempotency-Key` не отправляем | Фактическое тело; цель создаётся один раз на VU |
| `GET /v1/goals/{goalId}` | `targetMinor`, `savedMinor`, `deadline`, статусы `ACHIEVED/OVERDUE` и т.п. | `targetAmount`, `savedAmount`, `remainingAmount`, `progressPercent`, `targetDate`, `daysLeft`, `monthsLeft`, `recommendedMonthlyContribution`, `achieved`, `overdue`; статусы `ACTIVE/COMPLETED` | Фактические поля |
| `POST /v1/goals/{goalId}/contributions` | `amountMinor` (integer), возможно `409`; создание цели тоже идемпотентно | `Idempotency-Key` обязателен; тело `{amount, note}` (`BigDecimal`); новый взнос — `201`, повтор того же ключа и тела — `200` с тем же телом; превышение остатка — `422`; создание цели не идемпотентно | `amount`/`note`, `201` при создании, `200` при повторе |
| `POST /v1/budgets` | `Idempotency-Key` required, поля `month`, `plannedIncomeMinor`, `allocations[{categoryId, shareBasisPoints}]` | Заголовок объявлен `required = false` в контроллере, но сервис требует его (иначе `400`); повтор с тем же ключом/телом также возвращает `201` с тем же бюджетом | Всегда передаём ключ; оба ответа ожидаем `201` |
| `PUT /v1/budgets/{budgetId}` | `version`, `plannedIncomeMinor`, `allocations` | Дополнительно: изменять можно только бюджет **текущего** месяца; несовпадение версии — `409 VERSION_CONFLICT` | Обновление только для `PERF_CURRENT_MONTH`; конкурентные PUT с одной версией |
| `GET /v1/dashboard` | `month`; `Dashboard` с `topExpenses` как `Operation` | Совпадает; `budget` может быть `null`, `topExpenses`/`categories` могут быть пустыми | Фактические поля, разные месяцы |
| `GET /v1/notifications` | `cursor`, `limit` 1..100; `NotificationPage` | Совпадает: `{items, nextCursor}`; элемент списка — `Summary {id, type, text, createdAt}` | Фактические параметры и поля |
| `GET /v1/notifications/{id}` | `Notification` | Совпадает; `objectUrl` может быть `null` | Фактические поля |
| Очистка/категории/бюджет по месяцу | API-удаления и создания категорий, списка бюджетов, получения бюджета по месяцу нет | В коде их тоже нет. Есть только `GET /v1/categories`, `GET /v1/budgets/{id}` (id берётся из дашборда или `PERF_BUDGET_ID`) | Данные готовятся SQL-скриптами; id бюджета определяется через дашборд |

Дополнительные факты, важные для нагрузки:

- JWT: HS256, `sub` = UUID пользователя; срок по умолчанию 900 секунд;
  `/v1/auth/login` и `/actuator/health` — единственные публичные маршруты,
  остальные требуют Bearer-токен. Пароль проверяется `BCryptPasswordEncoder(12)` —
  логин намеренно CPU-затратен.
- PostgreSQL: `spring.datasource.hikari.maximum-pool-size: 10`,
  `connection-timeout: 5000` мс. Gatling-конфигурация эти значения **не меняет**.
- Flyway включён; таблицы транзакций партиционированы по месяцу.
- Bootstrap-пользователь создаётся только при `SPRING_PROFILES_ACTIVE=local` и
  `APP_BOOTSTRAP_ENABLED=true`. Публичной регистрации нет.
- Планировщик синхронизации (`SYNC_CRON`) и push-worker (`APP_PUSH_ENABLED`) по
  умолчанию могут быть активны. Для performance-окружения их нужно отключить:
  никаких реальных банковских/внешних интеграций во время теста.

## 3. Архитектура модуля

```text
performance-tests/
├── build.gradle
├── README.md
├── .gitignore
├── sql/
│   ├── seed-read-fixtures.sql
│   ├── provision-perf-users.sql
│   └── cleanup-performance-data.sql
└── src/
    ├── gatling/
    │   ├── java/org/example/performance/
    │   │   ├── AuthSimulation.java
    │   │   ├── TransactionSimulation.java
    │   │   ├── BudgetSimulation.java
    │   │   ├── GoalSimulation.java
    │   │   ├── DashboardSimulation.java
    │   │   ├── CategorySimulation.java
    │   │   ├── NotificationSimulation.java
    │   │   ├── FullUserJourneySimulation.java
    │   │   └── support/
    │   │       ├── PerfSettings.java      # env + presets + guardrails
    │   │       ├── LoadProfiles.java      # read (closed) / write (bounded) injection
    │   │       ├── PerfFeeders.java       # credential feeder (never logs secrets)
    │   │       ├── PerfHttp.java          # base URL, JSON headers, Bearer helper
    │   │       ├── PerfSteps.java         # login + JWT reuse + think time
    │   │       ├── PerfAssertions.java    # error-ratio gate (not latency SLO)
    │   │       ├── PerfIds.java           # run id, unique idempotency keys/names
    │   │       └── JsonBody.java          # safe JSON request bodies
    │   └── resources/
    │       ├── performance-profiles.properties
    │       └── logback.xml
    └── test/java/org/example/performance/support/PerfSettingsTest.java
```

Технические решения:

- плагин **`io.gatling.gradle` 3.17.0**, Gatling **3.17.0** (версия по умолчанию
  плагина), Java DSL (`io.gatling.javaapi.core.*`, `io.gatling.javaapi.http.*`),
  Java Toolchain **25**;
- официальная документация плагина на момент аудита указывала тестирование до
  Gradle 8.6. Фактически в этом проекте проверены компиляция, unit-тесты модуля
  и запуск симуляций на **Gradle Wrapper 9.2.0** с плагином 3.17.0. При
  обновлении плагина/Gradle совместимость нужно перепроверять;
- `includeMainOutput = false`, `includeTestOutput = false`: модуль не имеет
  зависимостей от классов backend, Spring, Testcontainers или тестовых
  фикстур. В `settings.gradle` добавлен только `include 'performance-tests'`;
  существующие версии зависимостей не менялись;
- сценарии независимы: каждый класс симуляции запускается отдельно;
- профили и все числовые параметры читаются из `PERF_*`; значения по умолчанию
  профилей лежат в `performance-profiles.properties`, а не в классах сценариев;
- секреты не хранятся в коде и не печатаются: логины/пароли приходят из
  окружения или CSV-файла, JWT остаётся только в памяти сессии Gatling;
- `PerfSettingsTest` (JUnit 6.0.3) проверяет пресеты, валидацию, CSV-парсер и
  защитные ограничения target/write без обращения к сети.
- в корне репозитория добавлен отдельный
  [`docker-compose.performance.yml`](../docker-compose.performance.yml) только с
  PostgreSQL и backend (без фиксированных `container_name` и без внешних
  сервисов), чтобы performance-стек мог работать одновременно с dev-стеком.

## 4. Реализованные сценарии

Все названия запросов в HTML-отчёте начинаются с метода и маршрута, поэтому
метрики каждого endpoint видны отдельно.

| Симуляция (FQN в `org.example.performance`) | Тип | Что реально вызывает | Проверки |
|---|---|---|---|
| `AuthSimulation` | read-only | `POST /v1/auth/login`, `GET /v1/auth/me` | `200`, `Cache-Control: no-store`, `accessToken`, `tokenType=Bearer`, `expiresInSeconds>0`, повторное использование JWT в `/me` |
| `CategorySimulation` | read-only | `GET /v1/categories` | `200`, JSON-массив, поля первой категории при наличии данных |
| `TransactionSimulation` | read-only | `GET /v1/transactions` с `month` и `limit`; следующая страница по `nextCursor`; прошлый месяц; `type=EXPENSE`; `categoryId` + `type=EXPENSE`; `GET /v1/transactions/{id}` | `200`, `items` — массив, `limit` эхом, курсор/деталь — только если есть id; фильтр по категории — если есть категория |
| `BudgetSimulation` | **write, ограниченный** | `GET /v1/categories`, `POST /v1/budgets`, повтор `POST` с тем же `Idempotency-Key`, `GET /v1/budgets/{id}`, `PUT /v1/budgets/{id}` (v1→v2), затем `PERF_BUDGET_CONCURRENT_UPDATES` параллельных `PUT` с версией 2, финальный `GET` | `201`/`201` с одинаковым id при идемпотентном повторе; `200` и version=2 после update; параллельные `PUT` — `200` или `409`; финальный `GET` — ровно version=3 и доход победившего запроса (оптимистическая блокировка) |
| `GoalSimulation` | **write, ограниченный** | `POST /v1/goals`, `GET /v1/goals`, `GET /v1/goals/{id}`, `POST /v1/goals/{id}/contributions` (10, повтор ключа, 5, два параллельных взноса по 7 с одним новым ключом), финальный `GET`, `GET /v1/goals` | Создание одного `ACTIVE` goal на аккаунт; повтор ключа — `200` и тот же `contribution.id`; параллельные взносы с одним ключом — `200/201`; итог `savedAmount = 10 + 5 + 7 = 22`, а не 29 (ровно одно применение) |
| `DashboardSimulation` | read-only | `GET /v1/dashboard?month=...` для каждого месяца из `PERF_MONTHS` | `200`, `month` эхом, `currency=RUB`, числовые суммы ≥ 0, `categories`/`topExpenses` — массивы, `budget` nullable |
| `NotificationSimulation` | read-only | `GET /v1/notifications?limit=...`, следующая страница по курсору, `GET /v1/notifications/{id}` | `200`, `items` — массив, `nextCursor` nullable; деталь возвращает `id`, `type`, `month`, `category`, `spentMinor`, `limitMinor`; `objectUrl` nullable |
| `FullUserJourneySimulation` | read-only | Логин → категории → транзакции (+деталь) → бюджет → цели (+деталь) → дашборд → уведомления (+деталь) | Все промежуточные `200` и структура ответов; отсутствующие опциональные данные пропускают только зависящий от них detail-запрос |

Особенности бюджета и целей:

- `BudgetSimulation` создаёт один бюджет на аккаунт за `PERF_CURRENT_MONTH`
  (уникальность `user_id + period_start`). Поэтому **каждому VU нужен отдельный
  аккаунт** и чистая БД перед повтором. Одновременная проверка версий выполняется
  параллельными `PUT` внутри одного VU (`httpConcurrentRequests`), а не общим
  бюджетом между VU.
- `GET /v1/budgets/{budgetId}` в полном сценарии использует `PERF_BUDGET_ID`,
  иначе сначала вызывает `GET /v1/dashboard` для получения `budget.id`
  (бюджет может быть `null`), затем читает сам бюджет.
- `GoalSimulation` тоже требует отдельный аккаунт на VU: так проще гарантировать
  изоляцию данных; при этом id/имя цели/ключи идемпотентности всё равно
  уникальны для каждого запуска и VU (`PerfIds`). При достижении цели или
  превышении остатка сценарий не рассчитан — целевая сумма 1000, взносы 22.

Что осознанно **не покрыто**:

- `PUT /v1/transactions/{id}/category`, `GET /v1/history*`,
  `/v1/transactions/{id}/history` — не входят в приоритетные направления
  задания и меняют состояние/требуют отдельного объёма данных;
- `/v1/sync*`, same-bank, same-notification/push — интеграционные границы и
  внешние сервисы; во время performance-теста их нужно отключать, а не нагружать
  через backend;
- `POST /v1/budgets` без `Idempotency-Key`, невалидные входы, негативные
  сценарии, rate limiting, 401/403 — это функциональные/security-проверки
  Postman и интеграционных тестов, а не performance-профиль;
- автоматическая классификация, создание/изменение категорий (API их не имеет),
  удаление сущностей (API их не имеет).

## 5. Модель нагрузки и профили

**Read-only симуляции** используют закрытую модель (`injectClosed`):

```text
rampConcurrentUsers(1).to(PERF_USERS).during(PERF_RAMP_SECONDS)   # если users > 1 и ramp > 0
constantConcurrentUsers(PERF_USERS).during(PERF_HOLD_SECONDS)
```

`PERF_USERS` — целевое число одновременно работающих виртуальных пользователей
(concurrent VUs), а не RPS. Длительность plateau — `PERF_HOLD_SECONDS`. Каждый
VU живёт до завершения своей сессии; при постоянной конкурентности Gatling
заменяет завершившихся новыми. Дополнительно в конце каждой сессии — пауза
`PERF_THINK_TIME_MS`.

**Write-симуляции** (`BudgetSimulation`, `GoalSimulation`) используют
ограниченную однопроходную открытую модель: `PERF_USERS` пользователей
вводятся один раз (`rampUsers(PERF_USERS).during(PERF_RAMP_SECONDS)`, либо
`atOnceUsers` при `PERF_USERS=1`/`ramp=0`), каждый выполняет сценарий **один
раз**. `PERF_HOLD_SECONDS` для них игнорируется. Это осознанное ограничение:
оно делает количество создаваемых записей предсказуемым и не позволяет
бесконтрольно плодить бюджеты/цели.

Профили (значения по умолчанию, все переопределяются окружением):

| Профиль (`PERF_PROFILE`) | `PERF_USERS` | `PERF_RAMP_SECONDS` | `PERF_HOLD_SECONDS` | `PERF_THINK_TIME_MS` | `PERF_MAX_FAILED_PERCENT` | Назначение |
|---|---:|---:|---:|---:|---:|---|
| `smoke` (по умолчанию) | 1 | 2 | 8 | 0 | 0 | короткая проверка корректности Gatling и приложения |
| `normal` | 25 | 30 | 180 | 200 | 0 | постепенный выход на 25–50 VU и стабильная нагрузка |
| `stress` | 100 | 60 | 180 | 100 | 100 | рост до 100+ VU, поиск деградации; **только выделенное окружение** |
| `soak` | 10 | 30 | 1800 | 500 | 100 | длительная нагрузка для поиска утечек/деградации |

`PERF_MAX_FAILED_PERCENT=100` у stress/soak означает «не валить прогон
автоматически по ошибкам»: цель stress — найти точку деградации, отчёт всё
равно покажет KO/ошибки. Это значение можно переопределить, чтобы получить
gate в конкретном эксперименте. Для smoke/normal по умолчанию 0 — любые
неожидаемые 4xx/5xx/проверки считаются ошибкой корректности.

## 6. Предварительные требования

- JDK 25 (проект собирается toolchain 25, Gradle Wrapper 9.2.0);
- Docker Desktop/Docker Engine + Compose v2 — для варианта с контейнерами и
  Testcontainers/PostgreSQL; для уже готового тестового стенда достаточно сети
  до него;
- **отдельная тестовая БД** (например, `smart_budget_perf`) и отдельный
  тестовый пользователь(и); не использовать production-данные и реальные
  банковские интеграции;
- тестовый аккаунт с известным паролем (создаётся bootstrap или SQL-скриптом);
- отключённые push/sync на тестовом backend: `APP_PUSH_ENABLED=false` и
  `SYNC_CRON` в далёкое будущее (например, `0 0 0 1 1 *`);
- для stress/soak — отдельный стенд, достаточные ресурсы load generator,
  мониторинг и подтверждение `PERF_CONFIRM_NON_PROD=true`;
- никогда не запускать stress/soak на production; встроенные guardrails
  (раздел 9) — дополнительная, а не единственная защита.

## 7. Запуск приложения для нагрузочного теста

### Вариант A. Изолированный performance-стек через Docker Compose

Не используйте для нагрузочного теста корневой `docker-compose.yml`: он
предназначен для dev-стенда и задаёт фиксированные `container_name`
(`finance-app-backend`, `finance-app-db`, …). Второй стек через этот файл
конфликтует с уже запущенным dev-стеком.

Для performance-тестов добавлен отдельный
[`docker-compose.performance.yml`](../docker-compose.performance.yml). Он:

- не задаёт `container_name`, поэтому Compose использует отдельный проект
  `very-smart-budget-performance`, свои сеть и volume и **не конфликтует** с
  запущенным `finance-app`;
- поднимает только PostgreSQL 16 и backend: same-bank, same-notification и
  swagger не нужны;
- отключает push-worker и синхронизацию (`APP_PUSH_ENABLED=false`,
  `SYNC_CRON` в далёком будущем), публикует порты только на `127.0.0.1`;
- использует отдельную БД `smart_budget_perf` и пользователя `perf_user`.

Обязательные переменные окружения для compose (не коммитьте значения):
`PERF_DB_PASSWORD`, `PERF_JWT_SECRET`, `PERF_BOOTSTRAP_EMAIL`,
`PERF_BOOTSTRAP_PASSWORD`. Необязательные: `PERF_DB_NAME` (по умолчанию
`smart_budget_perf`), `PERF_DB_USER` (`perf_user`), `PERF_DB_PORT` (`55432`),
`PERF_BACKEND_PORT` (`18080`). Корневой `.env` не требуется и не изменяется.

Linux/macOS:

```bash
export PERF_DB_PASSWORD="$(openssl rand -hex 12)"
export PERF_JWT_SECRET="$(openssl rand -base64 32 | tr -d '\n')"
export PERF_BOOTSTRAP_EMAIL="perf-read@example.test"
export PERF_BOOTSTRAP_PASSWORD="$(openssl rand -hex 16)"

docker compose -f docker-compose.performance.yml up -d --build --wait --wait-timeout 420
docker compose -f docker-compose.performance.yml ps
```

Windows PowerShell:

```powershell
$env:PERF_DB_PASSWORD = -join ((1..24) | ForEach-Object { '{0:x}' -f (Get-Random -Max 16) })
$env:PERF_BOOTSTRAP_EMAIL = "perf-read@example.test"
$env:PERF_BOOTSTRAP_PASSWORD = -join ((1..32) | ForEach-Object { '{0:x}' -f (Get-Random -Max 16) })
$bytes = New-Object byte[] 32
[System.Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($bytes)
$env:PERF_JWT_SECRET = [Convert]::ToBase64String($bytes)

docker compose -f docker-compose.performance.yml up -d --build --wait --wait-timeout 420
docker compose -f docker-compose.performance.yml ps
```

Backend будет доступен на `http://127.0.0.1:18080` (`PERF_BACKEND_PORT`),
health — `/actuator/health`. После прогона:
`docker compose -f docker-compose.performance.yml down -v` — это удалит
**только** volume и сеть performance-проекта; запущенный dev-стек останется
нетронутым. Значение `$env:PERF_BOOTSTRAP_PASSWORD` (или
`PERF_BOOTSTRAP_PASSWORD`) используйте как `PERF_PASSWORD` для read-аккаунта
`perf-read@example.test`.

Если ранее использовалась ранняя версия инструкции с `-p finance-perf` и
возник конфликт имён с dev-контейнерами, удалите только остатки того проекта
(он не связан с `finance-app`): `docker network rm finance-perf_finance-net`
и `docker volume rm finance-perf_postgres_data` — либо
`docker compose -p finance-perf down -v --remove-orphans`. Убедитесь, что в
выводе `docker ps -a` нет контейнеров проекта `finance-perf`. После этого
используйте команды выше с `docker-compose.performance.yml`.

### Вариант B. Уже есть выделенный тестовый стенд

Достаточно указать `PERF_BASE_URL` на него, `PERF_TARGET_ENV=test` (или
`local`/`staging`) и, для удалённого хоста,
`PERF_ALLOW_REMOTE_TARGET=true`. Учётные данные и тестовая БД должны быть
подготовлены на этом стенде. Не указывайте URL production.

Для нативного запуска без Compose нужны переменные backend:
`SPRING_DATASOURCE_URL/USERNAME/PASSWORD` (отдельная БД),
`SPRING_PROFILES_ACTIVE=local`, `APP_BOOTSTRAP_ENABLED=true`,
`APP_BOOTSTRAP_USER_EMAIL/PASSWORD`, `JWT_SECRET_BASE64` (≥32 случайных байта),
`APP_PUSH_ENABLED=false`, `SYNC_CRON=0 0 0 1 1 *`, `SERVER_PORT=8080`.
Flyway создаст схему при первом старте.

## 8. Подготовка тестовых данных

Ниже команды для performance-compose
(`-f docker-compose.performance.yml`). Если стек запущен иначе, выполните те
же SQL-скрипты через свой `psql`.

### 8.1 Read-only пользователь и фикстуры

Пользователь `perf-read@example.test` создаётся bootstrap-механизмом backend
из раздела 7. Затем создайте для него детерминированный набор: 2 категории,
бюджет на месяц, 24 операции (20 EXPENSE + 4 INCOME), цель и 3 уведомления.

Linux/macOS:

```bash
export PERF_READ_EMAIL="perf-read@example.test"
export PERF_MONTH="$(date -u +%Y-%m)"
docker compose -f docker-compose.performance.yml exec -T postgres sh -c \
  'psql -U "$POSTGRES_USER" -d "$POSTGRES_DB" -v ON_ERROR_STOP=1 \
   -v perf_email='"${PERF_READ_EMAIL}"' -v perf_month='"${PERF_MONTH}"' -f -' \
  < performance-tests/sql/seed-read-fixtures.sql
```

Windows PowerShell:

```powershell
$env:PERF_READ_EMAIL = "perf-read@example.test"
$env:PERF_MONTH = (Get-Date).ToUniversalTime().ToString("yyyy-MM")
docker compose -f docker-compose.performance.yml cp performance-tests/sql/seed-read-fixtures.sql postgres:/tmp/seed-read-fixtures.sql
docker compose -f docker-compose.performance.yml exec -T -e PERF_EMAIL=$env:PERF_READ_EMAIL -e PERF_MONTH=$env:PERF_MONTH postgres sh -c 'psql -U "$POSTGRES_USER" -d "$POSTGRES_DB" -v ON_ERROR_STOP=1 -v perf_email="$PERF_EMAIL" -v perf_month="$PERF_MONTH" -f /tmp/seed-read-fixtures.sql'
```

Скрипт идемпотентен: повторно пересоздаёт только свои операции с
`merchant_name LIKE 'Perf Merchant %'` и описанием `Gatling read-only fixture`
за указанный месяц; бюджет/цель/уведомления создаются при отсутствии. Для
месяца, отличного от текущего UTC-месяца backend, задайте `PERF_MONTH` явно.
Если backend работает в другом часовом поясе (`app.time-zone`), для
write-сценариев выставьте `PERF_CURRENT_MONTH` в его текущий месяц.

### 8.2 Отдельные аккаунты для write-сценариев и нагрузки

`BudgetSimulation` и `GoalSimulation` требуют `PERF_ALLOW_WRITES=true`.
При `PERF_USERS > 1` нужен CSV-файл с как минимум `PERF_USERS` **разными**
логинами (проверяется до отправки первого запроса). Создайте тестовых
пользователей SQL-скриптом (нужен `pgcrypto`; в официальном образе
`postgres:16` он есть) и CSV с заголовком `login,password`. Пароль не входит в
репозиторий.

Linux/macOS:

```bash
export PERF_WRITE_PASSWORD="$(openssl rand -hex 16)"
docker compose -f docker-compose.performance.yml exec -T -e PERF_WRITE_PASSWORD="${PERF_WRITE_PASSWORD}" postgres sh -c \
  'psql -U "$POSTGRES_USER" -d "$POSTGRES_DB" -v ON_ERROR_STOP=1 \
   -v perf_email_prefix=perf-write -v perf_user_count=25 \
   -v perf_password="$PERF_WRITE_PASSWORD" -f -' \
  < performance-tests/sql/provision-perf-users.sql

{
  echo 'login,password'
  for i in {1..25}; do
    printf 'perf-write%03d@example.test,%s\n' "$i" "${PERF_WRITE_PASSWORD}"
  done
} > /tmp/vsb-perf-users.csv
chmod 600 /tmp/vsb-perf-users.csv
export PERF_USERS_FILE=/tmp/vsb-perf-users.csv
```

Windows PowerShell:

```powershell
$env:PERF_WRITE_PASSWORD = -join ((1..32) | ForEach-Object { '{0:x}' -f (Get-Random -Max 16) })
docker compose -f docker-compose.performance.yml cp performance-tests/sql/provision-perf-users.sql postgres:/tmp/provision-perf-users.sql
docker compose -f docker-compose.performance.yml exec -T -e PERF_WRITE_PASSWORD=$env:PERF_WRITE_PASSWORD postgres sh -c 'psql -U "$POSTGRES_USER" -d "$POSTGRES_DB" -v ON_ERROR_STOP=1 -v perf_email_prefix=perf-write -v perf_user_count=25 -v perf_password="$PERF_WRITE_PASSWORD" -f /tmp/provision-perf-users.sql'
$lines = @('login,password')
1..25 | ForEach-Object { $lines += ('perf-write{0:D3}@example.test,{1}' -f $_, $env:PERF_WRITE_PASSWORD) }
$env:PERF_USERS_FILE = Join-Path $env:TEMP 'vsb-perf-users.csv'
Set-Content -Path $env:PERF_USERS_FILE -Value $lines -Encoding ASCII
```

Файл пользователя лежит во временной папке; в репозитории он не нужен (модуль
игнорирует `users*.csv` и `*.local.csv`). Для `PERF_USERS=1` можно использовать
один аккаунт из `PERF_LOGIN`/`PERF_PASSWORD` (например,
`perf-write001@example.test` или bootstrap-пользователя, у которого ещё нет
бюджета на текущий месяц).

### 8.3 Очистка после write-прогонов

Удаляет бюджеты, цели (каскадно взносы), idempotency-записи, уведомления,
операции и банковские подключения пользователей с указанным префиксом email;
пользователи и категории остаются. **Только для выделенной тестовой БД.**

Linux/macOS:

```bash
docker compose -f docker-compose.performance.yml exec -T postgres sh -c \
  'psql -U "$POSTGRES_USER" -d "$POSTGRES_DB" -v ON_ERROR_STOP=1 \
   -v perf_email_prefix=perf-write -f -' \
  < performance-tests/sql/cleanup-performance-data.sql
```

Windows PowerShell:

```powershell
docker compose -f docker-compose.performance.yml cp performance-tests/sql/cleanup-performance-data.sql postgres:/tmp/cleanup-performance-data.sql
docker compose -f docker-compose.performance.yml exec -T postgres sh -c 'psql -U "$POSTGRES_USER" -d "$POSTGRES_DB" -v ON_ERROR_STOP=1 -v perf_email_prefix=perf-write -f /tmp/cleanup-performance-data.sql'
```

Очистку `perf-write` нужно выполнять перед повторным `BudgetSimulation` и после
write-прогонов. Read-fixtures живут под `perf-read`; если очистить и его,
повторите `seed-read-fixtures.sql`. При `PERF_USERS=1` можно использовать
отдельный `perf-write001` и не смешивать с read-пользователем.

## 9. Переменные окружения и защитные ограничения

| Переменная | По умолчанию | Назначение |
|---|---|---|
| `PERF_PROFILE` | `smoke` | `smoke`, `normal`, `stress`, `soak`; выбирает пресет из `performance-profiles.properties` |
| `PERF_BASE_URL` | `http://localhost:8080` | Базовый URL backend под тестом (без пути/query) |
| `PERF_TARGET_ENV` | `local` | Только `local`, `test`, `staging`; production отклоняется |
| `PERF_USERS` | из профиля | Read: число одновременных VU на plateau. Write: число одноразовых VU (аккаунтов) |
| `PERF_RAMP_SECONDS` | из профиля | Длительность ramp |
| `PERF_HOLD_SECONDS` | из профиля | Длительность plateau read-сценариев; write игнорируют |
| `PERF_THINK_TIME_MS` | из профиля | Пауза в конце сессии read-сценария (мс) |
| `PERF_MAX_FAILED_PERCENT` | из профиля | Допустимый процент неуспешных запросов для assertion; не latency-SLO |
| `PERF_LOGIN`, `PERF_PASSWORD` | нет | Один тестовый аккаунт (read-only, либо write при 1 VU) |
| `PERF_USERS_FILE` | нет | Путь к CSV `login,password`; взаимоисключающе с `PERF_LOGIN/PASSWORD`; для write при `PERF_USERS>1` обязателен и первые N логинов должны быть различны |
| `PERF_ALLOW_WRITES` | `false` | Обязательное явное разрешение для `BudgetSimulation`/`GoalSimulation` |
| `PERF_ALLOW_REMOTE_TARGET` | `false` | Разрешает не-local/private/test хост (например, выделенный staging) |
| `PERF_CONFIRM_NON_PROD` | `false` | Обязательное подтверждение для тяжёлых `stress`/`soak` |
| `PERF_MONTH` | текущий UTC-месяц | Месяц read-фильтров (`YYYY-MM`) |
| `PERF_CURRENT_MONTH` | текущий UTC-месяц | «Текущий месяц» для budget write; должен совпадать с `app.time-zone` backend |
| `PERF_MONTHS` | `PERF_MONTH` и предыдущий месяц | Список месяцев для дашборда/полного сценария через запятую |
| `PERF_TRANSACTION_LIMIT` | 50 | `limit` списка транзакций, 1..200 |
| `PERF_PAGE_LIMIT` | 50 | `limit` целей/уведомлений, 1..100 |
| `PERF_BUDGET_CONCURRENT_UPDATES` | 2 | Число параллельных PUT с одной версией, 2..8 (при 8 часть ждёт свободного соединения при лимите Gatling 6 на хост) |
| `PERF_TRANSACTION_ID`, `PERF_CATEGORY_ID`, `PERF_BUDGET_ID`, `PERF_GOAL_ID`, `PERF_NOTIFICATION_ID` | нет | Необязательные id для детальных запросов/фильтра; иначе берутся из реальных list/dashboard-ответов |
| `PERF_RUN_ID` | timestamp + random | Префикс уникальных idempotency-ключей/имён; задавайте для воспроизводимого поиска данных |

Встроенные guardrails (`PerfSettings.validateTarget`):

1. `PERF_BASE_URL` должен быть абсолютным `http(s)` URL без userinfo/query;
2. `PERF_TARGET_ENV` вне `local/test/staging` отклоняется; хост, содержащий
   `prod`, отклоняется;
3. не-local хост требует `PERF_ALLOW_REMOTE_TARGET=true`;
4. `stress`/`soak` требуют `PERF_CONFIRM_NON_PROD=true`;
5. write-симуляции требуют `PERF_ALLOW_WRITES=true`;
6. при write с `PERF_USERS>1` проверяется наличие минимум N различных логинов
   в начале CSV.

Это защита от случайного запуска, а не изоляция сети: на машине с доступом к
production ответственность за отдельный тестовый стенд и firewall остаётся на
операторе. Не запускайте тяжёлые профили с ноутбука, имеющего VPN в prod.

## 10. Команды запуска симуляций

Один раз задайте окружение в текущей оболочке. Пример для Linux/macOS:

```bash
export PERF_BASE_URL="http://127.0.0.1:8080"
export PERF_TARGET_ENV="local"
export PERF_LOGIN="perf-read@example.test"
export PERF_PASSWORD="$PERF_READ_PASSWORD"   # из вашего хранилища секретов
export PERF_PROFILE="smoke"
export PERF_MONTH="$(date -u +%Y-%m)"
export PERF_CURRENT_MONTH="$PERF_MONTH"
```

Windows PowerShell:

```powershell
$env:PERF_BASE_URL = "http://127.0.0.1:8080"
$env:PERF_TARGET_ENV = "local"
$env:PERF_LOGIN = "perf-read@example.test"
$env:PERF_PASSWORD = "<пароль из вашего хранилища секретов>"
$env:PERF_PROFILE = "smoke"
$env:PERF_MONTH = (Get-Date).ToUniversalTime().ToString("yyyy-MM")
$env:PERF_CURRENT_MONTH = $env:PERF_MONTH
```

Запуск конкретной симуляции (Linux/macOS / Windows PowerShell):

| Симуляция | Linux/macOS | Windows PowerShell |
|---|---|---|
| Auth | `./gradlew :performance-tests:gatlingRun --simulation=org.example.performance.AuthSimulation` | `.\gradlew.bat :performance-tests:gatlingRun --simulation=org.example.performance.AuthSimulation` |
| Transactions | `./gradlew :performance-tests:gatlingRun --simulation=org.example.performance.TransactionSimulation` | `.\gradlew.bat :performance-tests:gatlingRun --simulation=org.example.performance.TransactionSimulation` |
| Budget (write) | `./gradlew :performance-tests:gatlingRun --simulation=org.example.performance.BudgetSimulation` | `.\gradlew.bat :performance-tests:gatlingRun --simulation=org.example.performance.BudgetSimulation` |
| Goals (write) | `./gradlew :performance-tests:gatlingRun --simulation=org.example.performance.GoalSimulation` | `.\gradlew.bat :performance-tests:gatlingRun --simulation=org.example.performance.GoalSimulation` |
| Dashboard | `./gradlew :performance-tests:gatlingRun --simulation=org.example.performance.DashboardSimulation` | `.\gradlew.bat :performance-tests:gatlingRun --simulation=org.example.performance.DashboardSimulation` |
| Categories | `./gradlew :performance-tests:gatlingRun --simulation=org.example.performance.CategorySimulation` | `.\gradlew.bat :performance-tests:gatlingRun --simulation=org.example.performance.CategorySimulation` |
| Notifications | `./gradlew :performance-tests:gatlingRun --simulation=org.example.performance.NotificationSimulation` | `.\gradlew.bat :performance-tests:gatlingRun --simulation=org.example.performance.NotificationSimulation` |
| Full journey | `./gradlew :performance-tests:gatlingRun --simulation=org.example.performance.FullUserJourneySimulation` | `.\gradlew.bat :performance-tests:gatlingRun --simulation=org.example.performance.FullUserJourneySimulation` |

Для write-симуляций дополнительно:

```bash
export PERF_ALLOW_WRITES=true
# один аккаунт: PERF_LOGIN/PERF_PASSWORD; много VU: PERF_USERS_FILE (см. 8.2)
export PERF_USERS=1
./gradlew :performance-tests:gatlingRun --simulation=org.example.performance.BudgetSimulation
```

```powershell
$env:PERF_ALLOW_WRITES = "true"
$env:PERF_USERS = "1"
.\gradlew.bat :performance-tests:gatlingRun --simulation=org.example.performance.BudgetSimulation
```

Перед повторным `BudgetSimulation` выполните очистку (8.3): бюджет на
`PERF_CURRENT_MONTH` уже существует у аккаунта. `GoalSimulation` создаёт новую
цель при каждом запуске, поэтому после него тоже нужна очистка, чтобы не
накапливать записи.

Тесты самого модуля (без сети):

```bash
./gradlew :performance-tests:test
```

## 11. Запуск профилей нагрузки

Профиль выбирается переменной; числовые параметры из таблицы раздела 5 можно
переопределять. Пример normal на Linux/macOS:

```bash
export PERF_PROFILE=normal
./gradlew :performance-tests:gatlingRun --simulation=org.example.performance.FullUserJourneySimulation
```

Windows PowerShell:

```powershell
$env:PERF_PROFILE = "normal"
.\gradlew.bat :performance-tests:gatlingRun --simulation=org.example.performance.FullUserJourneySimulation
```

Stress — только на выделенном не-production стенде, после smoke/normal и с
включённым мониторингом:

```bash
export PERF_PROFILE=stress
export PERF_CONFIRM_NON_PROD=true
export PERF_USERS=100            # можно изменить; это цель, а не гарантия
./gradlew :performance-tests:gatlingRun --simulation=org.example.performance.DashboardSimulation
```

Soak — длительно, на стабильном уровне:

```bash
export PERF_PROFILE=soak
export PERF_CONFIRM_NON_PROD=true
export PERF_USERS=10
export PERF_HOLD_SECONDS=1800    # 30 минут; для реального soak увеличьте осознанно
./gradlew :performance-tests:gatlingRun --simulation=org.example.performance.FullUserJourneySimulation
```

Для `BudgetSimulation`/`GoalSimulation` в любом профиле действует
однопроходная модель (раздел 5): `normal` создаст 25 наборов записей, `stress`
— 100, `soak` — 10; `PERF_HOLD_SECONDS` не влияет. Не увеличивайте write-профили
без очистки и понимания объёма записей.

## 12. HTML-отчёты

Gatling сохраняет отчёт в:

```text
performance-tests/build/reports/gatling/<имя-симуляции>-<UTC-время>/index.html
performance-tests/build/reports/gatling/<имя-симуляции>-<UTC-время>/simulation.log
```

Откройте `index.html` в браузере. В отчёте смотрите:

- **Requests / Global** — количество запросов по каждому endpoint, OK/KO;
- **Response Time Percentiles** и **Response Time Distribution** — min, max,
  mean, median (p50), p75, p95, p99, число запросов в диапазонах;
- **Requests per Second** — пропускная способность по времени, а не только
  среднее;
- **Active Users** — фактическое число активных VU в каждый момент;
- **Errors** — типы ошибок (KO, таймауты, подключение, проверки);
- **Global Information** — итоговые request count и mean throughput (RPS).

Важно различать:

- **VU (virtual users)** — число моделируемых пользователей/сессий. В
  read-сценариях `PERF_USERS` задаёт целевое число одновременных VU;
- **RPS** — сколько HTTP-запросов в секунду реально выполняется. RPS — результат
  (concurrency / latency / think time), а не заданное число пользователей;
- **пропускная способность** — измеренный RPS/throughput в отчёте. В закрытой
  модели при росте задержки RPS падает, даже если VU остаётся 25/100; это один
  из главных сигналов деградации;
- **mean** чувствителен к выбросам; обязательно смотрите p95/p99 и максимум, а
  также распределение по времени (деградация к концу soak-прогона).

Отчёт — источник метрик, а не доказательство «приложение выдерживает N
пользователей». Утверждения о capacity допустимы только после
воспроизводимых baseline-прогонов на репрезентативном окружении и с
мониторингом.

## 13. Мониторинг во время нагрузочных тестов

Gatling показывает клиентскую сторону. Во время прогона отдельно собирайте
серверные метрики (CPU/RAM и БД) и сопоставляйте их по времени с ростом VU и
RPS.

- **CPU/RAM backend и PostgreSQL**:
  - Docker: `docker stats` (или `docker compose -f docker-compose.performance.yml stats`) для
    контейнеров backend/postgres; лучше снимать временной ряд (Prometheus/
    cAdvisor или скрипт), а не один срез;
  - хост/VM: `top`/`htop`/Task Manager/Performance Monitor; для контейнеров
    учитывайте, что `docker stats` показывает сумму по ядрам;
  - отдельно фиксируйте CPU load, RSS и OOM/GC-паузы backend (если включите
    JVM-мониторинг).
- **Соединения PostgreSQL**: запрос вида
  ```sql
  SELECT state, count(*)
  FROM pg_stat_activity
  WHERE datname = 'smart_budget_perf'
  GROUP BY state;

  SELECT count(*) AS active_total FROM pg_stat_activity
  WHERE datname = 'smart_budget_perf';

  SHOW max_connections;
  ```
  Дополнительно полезны `pg_stat_activity.wait_event_type`, `wait_event`,
  `pg_locks`, `pg_stat_database` (см. также `pg_stat_statements` для тяжёлых
  запросов — расширение нужно включить заранее).
- **HikariCP**: в `application.yml` сейчас `maximum-pool-size: 10` и
  `connection-timeout: 5000`. Actuator экспонирует только `health,info`, поэтому
  готовые Micrometer/Hikari-метрики через HTTP по умолчанию недоступны. Чтобы
  увидеть ожидание соединений, на тестовом стенде можно:
  - подключить JMX к backend (`-Dcom.sun.management.jmxremote...`) и смотреть
    MBean `com.zaxxer.hikari:type=Pool (HikariPool-1)` (active/idle/pending
    connections, connection timeout, acquisition time);
  - либо временно включить отдельный metrics-эндпоинт/Micrometer на тестовом
    стенде;
  - в логах HikariCP искать `Connection is not available, request timed out` и
    увеличить уровень логирования `com.zaxxer.hikari` только на время
    диагностики (логирование само добавляет нагрузку).
  **Не увеличивайте пул автоматически.** Сначала подтвердите гипотезу:
  например, active connections постоянно упирается в 10, pending/connection
  timeout растёт, CPU backend/PostgreSQL не насыщен, а время ожидания
  соединения составляет заметную часть latency. Только после этого
  экспериментируйте с размером пула отдельным изменением и сравнивайте с
  baseline.
- **Ошибки HTTP 5xx и таймауты**: в Gatling — KO/Errors и p99/max; в логах
  backend — stacktrace/исключения; в PostgreSQL — ошибки соединений/локи.
  Таймаут Gatling по умолчанию: connect 10 с, request 60 с (значения Gatling
  3.17; при необходимости меняйте через `gatling.conf` в ресурсах модуля или
  настройки плагина, но фиксируйте это в описании эксперимента). Клиентские
  ошибки подключения и таймауты не равны ошибкам backend — сопоставляйте обе
  стороны.

## 14. Ограничения тестирования

- Нагрузочный генератор и backend на одном хосте конкурируют за CPU/RAM;
  результаты smoke не являются capacity-оценкой. Для нормальных/stress/soak
  измерений используйте отдельную load-generator машину и репрезентативный
  стенд.
- Модель read-only — закрытая (concurrent users), write — ограниченная
  однопроходная. Это не open-model RPS-тест; выводы об RPS делайте по
  измеренному throughput и кривой latency, а не по числу VU.
- Read-fixtures малы (24 операции, 3 уведомления, 2 категории, 1 бюджет,
  1 цель). Для проверки запросов на больших объёмах/индексов нужен отдельный
  volume-набор; он не включён, чтобы не раздувать тестовую БД.
- AuthSimulation включает BCrypt cost 12 — это намеренно тяжёлая CPU-операция
  логина, а не показатель остальных API. Отдельно смотрите стоимость
  аутентифицированных read-запросов (JWT-проверка + запрос в БД) в других
  симуляциях.
- JWT живёт 900 секунд по умолчанию; каждая сессия логинится заново. Для
  очень длинных soak-сессий с переиспользованием токена нужен отдельный
  сценарий обновления токена (refresh-эндпоинта в API нет).
- Один JVM-генератор, `-Xmx1G` (можно изменить в `performance-tests/build.gradle`);
  на очень высоких нагрузках генератор сам может стать узким местом. Для
  распределённой нагрузки нужен Gatling Enterprise или несколько генераторов.
- Docker Desktop/WSL2 на Windows добавляет виртуализацию и не воспроизводит
  продовый профиль CPU/диска.
- Write-сценарии не проверяют конкурентное создание одного и того же бюджета
  между разными VU (для этого потребовался бы общий аккаунт и конфликт
  уникальности) — проверяется оптимистическая блокировка версий и
  идемпотентность; конкурентные взносы в одну цель одним ключом проверяются.
- Не запускайте write-сценарии на общем/чужом окружении и без очистки. API не
  предоставляет удаление — используйте только подготовленный SQL очистки на
  выделенной БД.
- Отсутствуют утверждённые SLO; пороги p95/p99 и RPS не заданы. Любые
  «красивые» числа из единичного smoke-прогона — не capacity-гарантия.

## 15. Порядок безопасного увеличения нагрузки

1. **Smoke**: 1 VU, профиль `smoke`, только read-симуляции или write с
   `PERF_ALLOW_WRITES=true` и одним отдельным аккаунтом. Убедиться: отчёт
   сформирован, KO = 0, все ожидаемые endpoint присутствуют в Requests.
2. Зафиксировать окружение: версия backend, конфигурация Hikari/Flyway,
   ресурсы хостов/Docker, объём тестовых данных, JIT/GC прогрев. Сделать
   несколько baseline-прогонов `normal` (25 VU) и сохранить отчёты.
3. Повышать нагрузку ступенями на **выделенном** не-production стенде:
   например, 25 → 50 → 100 VU (профиль `normal`/`stress`), между ступенями
   возвращать данные в исходное состояние, ждать стабилизации метрик и
   сохранять отчёты. Не менять одновременно пул, JVM и данные.
4. На каждой ступени смотреть: error ratio/5xx/timeouts, p95/p99/max и
   распределение во времени, RPS (растёт или плато), CPU/RAM backend/Postgres,
   число соединений и Hikari pending/timeouts. Остановить повышение при
   появлении ошибок/таймаутов, плато RPS с ростом latency или исчерпании
   ресурсов.
5. Только после стабильного baseline запускать `soak` (сначала 30 минут, затем
   при необходимости часы) и сравнивать начало/конец: растут ли latency/RSS/
   ошибки без роста полезной нагрузки.
6. Для каждого write-эксперимента: `cleanup` до/после, отдельные аккаунты,
   контроль числа созданных записей; не запускать write на общем стенде.
7. Формализовать SLO отдельно: на основе baseline и требований продукта
   согласовать целевые RPS, error rate и перцентили для конкретного
   железа/профиля; затем добавить их в процесс сравнения отчётов. До
   согласования latency-пороги не вводить.

## 16. CI

Добавлен отдельный workflow
[`.github/workflows/performance-smoke.yml`](../.github/workflows/performance-smoke.yml).
Он:

- запускается только вручную (`workflow_dispatch`) или по расписанию
  (еженедельно, понедельник 03:00 UTC); **не** на каждый push/PR;
- поднимает изолированный локальный Docker Compose стек на эфемерном
  GitHub-hosted runner с отдельной БД `smart_budget_perf`, генерирует
  эфемерные пароли/JWT (никаких секретов в репозитории), отключает push/sync;
- готовит read-only фикстуры, компилирует модуль, запускает unit-тесты модуля
  и smoke read-only симуляции: Auth, Categories, Transactions, Dashboard,
  Notifications, FullUserJourney — каждая с 1 VU;
- публикует HTML-отчёты Gatling (`gatling-smoke-report`) и результаты
  unit-тестов модуля как artifacts даже при падении (`if: always()`), затем
  удаляет стек и его volume;
- не запускает `BudgetSimulation`/`GoalSimulation` (write) и не запускает
  stress/soak. Полноценные нагрузочные тесты — вручную или по отдельному
  расписанию на выделенном окружении по инструкции выше.

Существующие `ci.yml`, `db-migration.yml`, `postman-newman.yml`, Postman-
коллекции и backend-тесты не изменялись.

## 17. Краткая шпаргалка

```bash
# Linux/macOS
export PERF_PROFILE=smoke PERF_BASE_URL=http://127.0.0.1:8080 PERF_TARGET_ENV=local
export PERF_LOGIN=perf-read@example.test PERF_PASSWORD="$PERF_READ_PASSWORD"
./gradlew :performance-tests:test
./gradlew :performance-tests:gatlingRun --simulation=org.example.performance.FullUserJourneySimulation
```

```powershell
# Windows PowerShell
$env:PERF_PROFILE = "smoke"; $env:PERF_BASE_URL = "http://127.0.0.1:8080"; $env:PERF_TARGET_ENV = "local"
$env:PERF_LOGIN = "perf-read@example.test"; $env:PERF_PASSWORD = "<из хранилища секретов>"
.\gradlew.bat :performance-tests:test
.\gradlew.bat :performance-tests:gatlingRun --simulation=org.example.performance.FullUserJourneySimulation
```
