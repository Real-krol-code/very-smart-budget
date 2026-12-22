# PROJECT GUIDE — very-smart-budget

> Актуально на 21.12.2026 для ветки `develop` и рабочего дерева после QA-актуализации.

## 1. Назначение и стек

Веб-приложение учёта личного бюджета: пользователь ведёт доходы/расходы, распределяет бюджет по категориям, импортирует банковские операции, классифицирует их, видит дашборд и историю, получает уведомления о порогах 80%/100% и копит на цели. Стек: **Java 25, Spring Boot 4.1.3, Gradle Wrapper 9.2.0, PostgreSQL 16, Flyway V1–V13, JUnit 5/6, Testcontainers, JaCoCo 0.8.14, Allure, Postman/Newman, Gatling, Docker Compose, GitHub Actions**.

Модули Gradle (корневой multi-project): `backend` (основной API), `same-bank` (QA-эмулятор внешнего банка), `same-notification` (QA-эмулятор push-доставки), `performance-tests` (отдельный Gatling-модуль, не входит в `check`/обычный CI).

## 2. Быстрый запуск

```bash
cp .env.example .env   # заполнить секреты/пользователя
docker compose up -d --build --wait --wait-timeout 420 postgres same-bank same-notification backend
# backend http://localhost:8080, actuator /actuator/health
# статический Swagger: docker compose up -d --build swagger -> http://localhost:8090/
```

Bootstrap-пользователь создаётся при `APP_BOOTSTRAP_ENABLED=true` (`SPRING_PROFILES_ACTIVE=local`), см. `.env.example` и [README.md](../README.md). Для нативного запуска используйте `docker-compose.db.yml`, `DB_URL/DB_USERNAME/DB_PASSWORD/JWT_SECRET_BASE64` и `./gradlew :same-bank:bootRun`, `./gradlew :backend:bootRun`.

### Переменные окружения (ключевые)

| Переменная | Назначение |
|---|---|
| `POSTGRES_DB/USER/PASSWORD`, `SPRING_DATASOURCE_*` | подключение к PostgreSQL |
| `JWT_SECRET_BASE64`, `JWT_ISSUER`, `JWT_EXPIRATION_SECONDS` | подпись/issuer/срок JWT; secret обязателен |
| `SAME_BANK_BASE_URL`, `SAME_BANK_SERVICE_TOKEN`, `SAME_BANK_CLIENT_ID` | backend → Same Bank; `clientId` входит в путь `/v1/clients/{clientId}/...`, default `finance-backend` |
| `SAME_BANK_SERVICE_TOKEN`, `SAME_BANK_DEMO_TOKEN` | токены клиентов `finance-backend`/`demo-client` в Same Bank |
| `APP_BOOTSTRAP_ENABLED/EMAIL/PASSWORD` | демо-пользователь для локального/QA-стенда |
| `APP_PUSH_ENABLED`, `APP_PUSH_BASE_URL`, `APP_PUSH_TOKEN`, `APP_PUSH_POLL_MS` | PushWorker → Same Notification Service |
| `SYNC_CRON`, `SAME_BANK_PAGE_SIZE` | расписание и размер страницы синхронизации |
| `APP_RATE_LIMIT_MAX_ATTEMPTS` (5), `APP_RATE_LIMIT_IP_MAX_ATTEMPTS` (60), `APP_RATE_LIMIT_REGISTRATION_MAX_ATTEMPTS` (5), `APP_RATE_LIMIT_WINDOW_SECONDS` (60) | лимиты входа (на IP+логин и общий на IP) и регистрации (на IP); 429 + `Retry-After` |
| `APP_RATE_LIMIT_TRUSTED_PROXIES` (пусто по умолчанию) | CIDR доверенных reverse proxy для `X-Forwarded-For`; без явной настройки заголовок игнорируется, цепочка разбирается справа налево |
| `app.time-zone` (default UTC) | границы месяца/дедайн/бюджета |
| `app.cursor-lifetime-seconds` (default 900) | TTL подписанного EventCursor (410 после истечения) |

Секреты не коммитятся; `.env` и `performance-tests/performance.env` в `.gitignore`.

## 3. Карта кода backend

| Пакет/класс | Ответственность |
|---|---|
| `auth/api/AuthController`, `auth/application/AuthService`, `LoginRateLimiter`, `ClientIpResolver` | register/login/me, JWT, rate limit, `Cache-Control: no-store` |
| `auth/security/JwtService`, `JwtAuthenticationFilter`, `SecurityConfig` | выпуск/проверка JWT, 401/403, stateless security |
| `finance/GoalController`, `GoalDtos`, `GoalService` | GoalCreate `{name,targetMinor,deadline}`, Idempotency-Key, список-массив, `ACTIVE/ACHIEVED/OVERDUE`, прогресс bp, календарные месяцы, взносы `{amountMinor}` атомарно с `FOR UPDATE`, replay/гонки, legacy null-deadline |
| `finance/TransactionController`, `TransactionDtos`, `TransactionQueryService`, `TransactionRepository` | `Operation` (`amountMinor`, `direction`, `description`, `category`, `version`, optional merchant/mcc); limit 1..100; EventCursor; detail/topExpenses |
| `finance/CategoryAssignmentService`, `HistoryController/Repository/Event`, `ChangeCategoryRequest` | ручная категоризация, optimistic version, история/снимки, objectUrl, событие/аудит в БД |
| `finance/TransactionImportService/Repository`, `TransactionSyncService/Repository`, `SameBankClient`, `SyncController`, `SyncScheduler`, `TransactionValidator` | импорт/дедупликация/изменённые дубли, sync `COMPLETE/PARTIAL/FAILED` и счётчики, scheduler, ручной sync, ошибки/повторы банка |
| `budget/BudgetController/Service/Repository`, `BudgetCalculator`, `Allocation/Share/Budget`, `CreateBudgetRequest/UpdateBudgetRequest` | создание/чтение/изменение бюджета месяца, распределение bp→minor, optimistic locking, только текущий месяц для PUT, Idempotency-Key |
| `budget/CategoryRepository`, `Category`, `BudgetLimitService`, `SpendingRepository/Service`, `DashboardController` | категории, расходы, лимиты, уведомления 80/100, дашборд, top-10, `usedBasisPoints=null` при нулевом лимите |
| `notification/NotificationController/Repository`, `Notification`, `PushOutboxRepository`, `PushWorker` | центр уведомлений, снимки, outbox, доставка 202/429/5xx/network с retry и FAILED/NO_RECIPIENT |
| `common/api/EventCursor`, `ApiException`, `ApiError`, `GlobalExceptionHandler`, `UuidDeserializer`; `common/application/IdempotencyService/Repository` | подписанные cursor-страницы TTL, единый `Error{code,message,details[{field,reason}]}`, 400/401/404/409/410/422/500/503, UUID-валидация, идемпотентность 24ч |
| `config/OpenApiConfig`, `SwaggerSecurityConfig`, `BootstrapAccountsRunner` | springdoc, security, bootstrap пользователя |
| `resources/db/migration/V1…V13` | Flyway-схема, ограничения, партиции, триггеры/функции, sync/уведомления/цели/idempotency |

Основной контракт Client API — [api-contract/openapi.yaml](../api-contract/openapi.yaml). Внутренние правила/повторы — [docs/api/contracts.md](api/contracts.md). Каталог `docs/api` (кроме contracts.md) по указанию пользователя не изменялся и находится вне зоны текущей работы; его старые OpenAPI-копии могут быть устаревшими.

## 4. Same Bank и Same Notification

**Same Bank** (`same-bank/`): `BankController` — `GET /v1/clients/{clientId}/users/{externalUserId}/transactions` (month required, cursor, limit 1..200), `POST /test/clients/{clientId}/users/{externalUserId}/transactions` (QA upsert), `POST/DELETE /test/faults` (HTTP_500/DELAY, count, externalUserId). `ServiceTokenFilter` требует `X-Service-Token` и запрещает чужой `clientId` (401/403), actuator/swagger открыты. `BankStore` — in-memory: `ext-user-1` (120 демо-операций текущего UTC-месяца), `ext-user-empty`, `ext-user-invalid` (3 валидные + 4 невалидные). При первом клиентском upsert демо-набор копируется в namespace клиента (`seedScopedUser`), поэтому scoped-запись не затеняет демо и остаётся изолированной от других клиентов. Модель операции — `BankTransaction{id,amount,currency,type,merchantName,mcc,description,occurredAt,status}`. `SameBankClient` backend ходит на scoped-маршрут с `SAME_BANK_CLIENT_ID`.

**Same Notification Service** (`same-notification/`): `PushController` — `POST /v1/push-notifications` (Authorization Bearer 202/401; recipientId contains fail → 503 `{"status":"UNAVAILABLE"}` + `Retry-After: 2`; contains reject → 400 `{"status":"REJECTED"}`; `Idempotency-Key` необязателен и определяет deliveryRequestId; `idempotencyKey=null` → новый UUID), `GET /test/delivered` — журнал принятых доставок в памяти. Модели `PushRequest{notificationId:UUID,recipientId,type,text}`, `Ack{status,notificationId,deliveryRequestId}`, `Delivered{...,at}`.

Фактическое поведение Same Bank и Same Notification подтверждается исходным кодом контроллеров, Java-тестами и Postman/Newman. Спецификации и Swagger в `docs/api` не изменялись по указанию пользователя и вне зоны работы.

## 5. Тестирование и покрытие

| Уровень | Команда | Что делает |
|---|---|---|
| Unit | `./gradlew test` | backend 179, same-bank 36, same-notification 10 (без тега `integration`); performance 11 — `:performance-tests:test` |
| Integration | `./gradlew :backend:integrationTest` | 74 теста с реальной PostgreSQL 16 через Testcontainers: Flyway V1–V13, SQL, репозитории, транзакции, конкурентность, цели/budget/notification/history/auth rate limit |
| Coverage | `./gradlew clean coverage` | запускает unit+integration по одному разу, строит unit/integration/combined + aggregate отчёты, проверяет **100%** пяти счётчиков в каждом модуле и aggregate |
| Allure | `./gradlew allureReport` | single-file HTML для каждого модуля, raw `build/allure-results` |
| Performance | `./gradlew :performance-tests:test :performance-tests:gatlingClasses`; `:performance-tests:gatlingRun --simulation=...` | Gatling-профили `load1000` (1000 VU/3 мин), `load5000` (5000/6), `load10000` (10000/10), плюс smoke/load25/load100/soak; тяжёлые не в PR CI |

JaCoCo: **Combined 100%** по Instructions/Branches/Lines/Methods/Classes во всех трёх модулях и aggregate. Числа и отдельные Unit/Integration показатели — [QA art/Coverage-Report.md](../QA%20art/Coverage-Report.md). Пороги 100%, `failOnViolation=true`; production-код из JaCoCo не исключался.

## 6. Postman/Newman

24 коллекции (234 запроса, 446 проверок; 0 падений в полном прогоне): `postman/collections/00…23`, окружение `FinanceApp_Local.postman_environment.json`, оркестратор `postman/scripts/qa-run.mjs`, SQL `postman/sql/00…03`, проверки `check-collections.mjs`/`check-environment.mjs`.

```powershell
cd postman
npm ci
npm run check:collections
npm run check:environment
node scripts/qa-run.mjs run --reset --push-test --scheduler-test --out reports/final
npm run qa:smoke        # короткий отдельный smoke: 00,01,02,03,04,08,12,17,18
npm run qa:regression   # полный regression alias
```

`qa-run run/ci` применяет SQL-датасет, пересоздаёт `same-bank` (in-memory demo state), сбрасывает `same-notification` при push-тесте, на время scheduler-коллекции включает `SYNC_CRON=*/10 * * * * *`, затем возвращает исходный cron. Коллекции используют актуальные DTO: Goals `name/targetMinor/deadline`, `Idempotency-Key`, `GoalView`, статус `ACHIEVED`; Transactions `Operation(amountMinor,direction,category,version)`, limit 1..100; Sync `COMPLETE/PARTIAL/FAILED` и новые счётчики; Same Bank scoped-URL и `sameBankClientId`; login rate-limit 429. Подробности — [postman/README.md](../postman/README.md), чек-лист — [QA art/Postman_Checklist.md](../QA%20art/Postman_Checklist.md).

## 7. Нагрузочное тестирование

`performance-tests/README.md` и `RUNBOOK.md` — архитектура, сценарии и запуск. Обновлены под текущий API: `amountMinor`, `direction`, массив целей, `Idempotency-Key`, `GET /transactions` без удалённых фильтров; изолированный performance-стек явно повышает пороги rate limiter (заголовок `X-Forwarded-For` от клиентов не доверяется). Профили: **`load1000` 1000 VU, ramp 30 + hold 150 = 180 с (3 мин); `load5000` 5000 VU, 60 + 300 = 360 с (6 мин); `load10000` 10000 VU, 120 + 480 = 600 с (10 мин)**. Все три требуют `PERF_CONFIRM_NON_PROD=true`, выделенный не-production стенд, достаточный `PERF_GATLING_HEAP`/распределённые генераторы; в обычный CI входит только smoke. Фактические тяжёлые прогоны не выдаются за выполненные без реального запуска.

## 8. CI/CD, QA-артефакты, ограничения

- `.github/workflows/ci.yml`: JDK 25, `./gradlew clean build --continue` (однократные unit/integration + 100% проверки модулей и aggregate), always генерация JaCoCo Unit/Integration/Combined/Aggregate + Allure без повторных тестов, публикация JaCoCo/Allure/JUnit/HTML.
- `.github/workflows/postman-newman.yml`: checks collections+environment, Compose build/up, Flyway query, полный Newman, логи при падении, отчёты, always down -v.
- `.github/workflows/performance-smoke.yml`: только read-only smoke на изолированном стеке. `.github/workflows/db-migration.yml` сохранён.
- QA-документы: [Test-Strategy](../QA%20art/Test-Strategy.md), [Test-Cases](../QA%20art/Test-Cases.md), [Contract-Code-Discrepancies](../QA%20art/Contract-Code-Discrepancies.md), [Coverage-Report](../QA%20art/Coverage-Report.md), [DB report](../QA%20art/DB_flywayV1_report.md), [Postman Checklist](../QA%20art/Postman_Checklist.md).

Известный технический долг: `audit_events`/`import_runs` созданы миграциями, но не используются Java-кодом (Client API этого не требует; sync пишет в `transaction_sync_runs`, история — в `transaction_category_history`). Тяжёлые Gatling-профили требуют отдельного выделенного стенда и не запускались на локальном ноутбуке; GitHub Actions workflow проверены статически и локальным воспроизведением, не удалённым запуском GitHub.
