# Very Smart Budget — карта проекта, запуск и тесты

Практическое руководство по репозиторию `Real-krol-code/very-smart-budget`
(ветка `feature/notif-test`): что за что отвечает, как сгенерировать `.env`,
как запустить приложение и как прогнать тесты.

## Быстрый старт

```powershell
Copy-Item .env.example .env                       # 1. шаблон окружения
# 2. впишите в .env результат: openssl rand -base64 32
docker compose up -d --build                      # 3. стек: http://localhost:8080
.\gradlew.bat test                                # 4. unit-тесты
cd postman; npm install; npm run qa -- --reset    # 5. API-тесты (стек уже поднят)
```

Подробности — в разделах 4 (`.env`), 5 (запуск) и 6 (тесты).

---

## Содержание

1. [Состав системы](#1-состав-системы)
2. [Требования к окружению](#2-требования-к-окружению)
3. [Какой файл за что отвечает](#3-какой-файл-за-что-отвечает)
4. [Генерация `.env`](#4-генерация-env)
5. [Запуск проекта](#5-запуск-проекта)
6. [Тесты](#6-тесты)
7. [Артефакты и отчёты](#7-артефакты-и-отчёты)
8. [CI на GitHub Actions](#8-ci-на-github-actions)
9. [Типовые проблемы](#9-типовые-проблемы)
10. [Связанные документы](#10-связанные-документы)

---

## 1. Состав системы

Проект — учебный «личный бюджет»: Spring Boot API, эмулятор банка и QA-обвязка.

| Компонент | Где | Порт | Назначение |
|---|---|---:|---|
| `backend` | `backend/` | 8080 | Основной Spring Boot API: аутентификация, бюджеты, цели, транзакции, синхронизация с банком |
| `same-bank` | `same-bank/` | 8081 | Отдельное приложение-эмулятор банковского API (in-memory данные, отдаёт операции по месяцам) |
| `postgres` | `docker-compose.yml` | 5432 (внутри Docker-сети) | PostgreSQL 16 + миграции Flyway, которые применяет backend |
| `partition-maintainer` | `docker-compose.yml` | — | Контейнер, который раз в сутки вызывает `maintain_transaction_partitions()` |
| `swagger` | `api-contract/` | 8090 | Статическая страница Swagger UI + OpenAPI-файл из `api-contract/openapi.yaml` |
| `pgadmin` | `docker-compose.yml` (профиль `tools`) | 5050 | Необязательный веб-клиент к БД |
| QA-стенд | `postman/` | — | 24 коллекции Postman/newman, SQL-набор данных, отчёты |

Схема БД создаётся миграциями `backend/src/main/resources/db/migration` при старте
backend (Flyway включён в `application.yml`, `spring.flyway.enabled: true`).

---

## 2. Требования к окружению

| Инструмент | Версия | Зачем |
|---|---|---|
| JDK | **25** | `java { toolchain { languageVersion = 25 } }` во всех модулях, образы `gradle:9-jdk25` / `eclipse-temurin:25-jre-alpine` |
| Gradle | **9.2.0** (wrapper) | `gradle/wrapper/gradle-wrapper.properties`; отдельно ставить не нужно |
| Docker Desktop / Docker Engine + Compose v2 | — | `docker compose` для стека и Testcontainers для интеграционных тестов |
| Node.js | **≥ 20** (CI — 22) | `postman/package.json` (`engines.node`), newman 6.2.3 |
| Git | — | Работа с ветками, `git rev-parse` в отчётах |

Проверка:

```powershell
java -version                    # ожидается 25.x
.\gradlew.bat --version          # Gradle 9.2.0
docker --version
docker compose version
node -v
```

> На Linux/macOS те же команды, но вместо `.\gradlew.bat` — `./gradlew`.
> Если `java -version` показывает 17/21, соберите проект через Docker
> (`docker compose build`) или переключите `JAVA_HOME` на JDK 25.

---

## 3. Какой файл за что отвечает

### 3.1. Корень репозитория

| Файл | Назначение |
|---|---|
| `settings.gradle` | Корневой Gradle-проект `very-smart-budget`, подключает модули `backend`, `same-bank` и `same-notification` |
| `build.gradle` | Настройки корневого проекта (Java, Spring Boot plugin, зависимости для корневой сборки) |
| `gradlew`, `gradlew.bat`, `gradle/wrapper/` | Gradle Wrapper 9.2.0 — единственный способ запускать сборку без установленного Gradle |
| `.env.example` | Шаблон переменных окружения; **единственный** env-файл в git (`.env`, `.env.*` игнорируются) |
| `docker-compose.yml` | Основной стек: `postgres`, `partition-maintainer`, `same-bank`, `backend`, `swagger`, профиль `tools` с `pgadmin` |
| `docker-compose.db.yml` | Только БД для локальной разработки: PostgreSQL на хосте `5433` + профиль `migration` с Flyway CLI. Его же использует workflow `db-migration.yml` |
| `Dockerfile` | **Устаревшая копия** сборки backend в корне (копирует несуществующий `./src`). Compose его не использует — сборка идёт через `backend/Dockerfile` и `same-bank/Dockerfile` |
| `.gitignore` | Игнорирует `.env`, `build/`, `.gradle/`, `postman/node_modules/`, `postman/reports/` |
| `README.md` | Витрина проекта: описание, ссылки на доски, быстрый запуск, состав команды |
| `package-lock.json` | Пустой lock-файл, оставшийся от старой ветки (`"packages": {}`). В сборке и тестах не участвует |
| `docs/` | Документация (см. 3.6) |
| `QA art/` | QA-артефакты: стратегия, тест-кейсы, чек-лист, отчёт по БД (см. 3.6) |
| `postman/` | QA-стенд API-тестов (см. 3.5) |
| `api-contract/` | Статический Swagger UI для контракта (см. 3.6) |
| `.github/workflows/` | CI-пайплайны (см. 3.7) |

### 3.2. `backend/` — сборка и конфигурация

| Файл | Назначение |
|---|---|
| `backend/build.gradle` | Java 25 toolchain, Spring Boot 4.1.3, зависимости (webmvc, jdbc, actuator, flyway, security, jjwt, springdoc), JaCoCo, Allure, задачи `integrationTest`, `coverage` и `jacocoTestCoverageVerification`; объединение `test.exec` + `integrationTest.exec`; блокирующая проверка 80% по instruction/branch/line/method/class |
| `backend/settings.gradle` | Отдельный `rootProject.name = 'backend'` — нужен, чтобы `backend/Dockerfile` собирал модуль как самостоятельный проект |
| `backend/Dockerfile` | Двухступенчатая сборка: `gradle:9-jdk25` → `eclipse-temurin:25-jre-alpine`, `EXPOSE 8080` |
| `backend/.dockerignore` | Исключает `build/`, `.gradle/` и прочее из Docker-контекста |
| `backend/src/main/resources/application.yml` | Конфигурация backend: порт, datasource, Flyway, JWT, bootstrap-пользователь, адрес Same Bank, cron синхронизации |
| `backend/src/test/resources/application-test.yml` | Тестовая конфигурация: тестовый JWT-ключ, отключённый bootstrap, «редкий» cron; datasource подставляет Testcontainers |

### 3.3. `backend/src/main/java` — код

Пакет `org.example`:

| Файл | За что отвечает |
|---|---|
| `FinanceApplication.java` | Точка входа Spring Boot (`@SpringBootApplication`), указана в `springBoot { mainClass }` |
| `Main.java` | Заглушка «Hello, World!» из шаблона, не используется |

**`auth/` — аутентификация и JWT**

| Файл | За что отвечает |
|---|---|
| `auth/api/AuthController.java` | `POST /v1/auth/login`, `GET /v1/auth/me` |
| `auth/api/LoginRequest.java`, `LoginResponse.java`, `CurrentUserResponse.java` | DTO запроса/ответа логина и текущего пользователя |
| `auth/application/AuthModule.java` | Интерфейс модуля (`login`, `authenticate`) — граница между web-слоем и реализацией |
| `auth/application/AuthService.java` | Проверка логина/пароля (BCrypt), выпуск JWT, разбор Bearer-токена; лимит пароля 72 байта |
| `auth/application/InvalidCredentialsException.java` | Ошибка «неверные учётные данные» (маппится в 401) |
| `auth/bootstrap/BootstrapAccountsRunner.java` | Создаёт bootstrap-пользователя при старте: только профиль `local` **и** `app.bootstrap.enabled=true`; пароль 12–72 байта; существующий пользователь не обновляется |
| `auth/domain/Actor.java` | Аутентифицированный субъект (`userId`) из JWT, попадает в контроллеры через `@AuthenticationPrincipal` |
| `auth/domain/UserAccount.java` | Запись пользователя из БД (id, email, hash, статус) |
| `auth/persistence/UserRepository.java` | SQL к таблице `users`: `findByLogin`, `isActive`, `updateLastLoginAt`, `insertIfAbsent` |
| `auth/security/JwtService.java` | Генерация и проверка JWT (HS256, `JWT_SECRET_BASE64`, issuer, TTL) |
| `auth/security/JwtAuthenticationFilter.java` | `OncePerRequestFilter`: читает `Authorization: Bearer`, кладёт `Actor` в SecurityContext |
| `auth/security/SecurityConfig.java` | Stateless-конфигурация Spring Security, BCrypt(12), правила доступа (публичны только `POST /v1/auth/login` и `GET /actuator/health`), JSON-ответы 401/403 |

**`budget/` — бюджеты и категории**

| Файл | За что отвечает |
|---|---|
| `budget/BudgetController.java` | `GET /v1/categories`, `POST /v1/budgets`, `GET /v1/budgets/{id}`, `PUT /v1/budgets/{id}`; обработка ошибок `Problem` |
| `budget/BudgetService.java` | Бизнес-логика бюджетов: список категорий, создание (идемпотентно по `Idempotency-Key`), чтение, обновление с проверкой версии и лимитов |
| `budget/BudgetCalculator.java` | Распределение суммы дохода по долям (basis points) с округлением |
| `budget/BudgetLimits.java` | Пересчёт использования лимита категории, advisory-lock, фиксация пересечения порога в `notification_outbox` |
| `budget/BudgetDtos.java` | DTO: `Category`, `Share`, `Allocation`, `Create`, `Update`, `Budget` (представление бюджета в ответах API) |

**`finance/` — цели, транзакции, синхронизация с банком**

| Файл | За что отвечает |
|---|---|
| `finance/GoalController.java` | `GET/POST /v1/goals`, `GET /v1/goals/{id}`, `POST /v1/goals/{id}/contributions` |
| `finance/GoalService.java` | Создание/чтение/список целей, пополнения, статусы `ACTIVE/COMPLETED/PAUSED/CANCELLED`, прогресс, курсорная пагинация |
| `finance/GoalDtos.java` | DTO целей, пополнений, страниц и ошибок валидации |
| `finance/TransactionController.java` | `GET /v1/transactions`, `GET /v1/transactions/{id}`, `PUT /v1/transactions/{id}/category` |
| `finance/TransactionQueryService.java` | Выборка транзакций с фильтрами и курсором, чтение одной, назначение категории с контролем версии |
| `finance/TransactionSyncService.java` | Синхронизация подключения за месяц: блокировка от параллельных прогонов, `SyncResult`, ручной запуск (`MANUAL`/`SCHEDULED`) |
| `finance/TransactionImportService.java` | Импорт одной банковской операции: валидация, upsert, идемпотентность по ключу операции, результат `Outcome` |
| `finance/TransactionValidator.java` | Правила валидации операции: id, сумма `NUMERIC(19,4)`, ISO-4217, типы, статусы, месяц, MCC, длина merchant |
| `finance/TransactionDtos.java` | DTO транзакций (`TransactionView`, `TransactionPage`, `CategoryAssignment`) |
| `finance/SyncController.java` | `POST /v1/sync/bank-connections/{connectionId}` — принудительный импорт операций |
| `finance/SyncScheduler.java` | `@Scheduled(cron = "${sync.cron}")`: синхронизирует все активные подключения `SAME_BANK` |
| `finance/SchedulingConfig.java` | `@EnableScheduling` |
| `finance/SameBankClient.java` | HTTP-клиент к Same Bank (`RestClient`), заголовок `X-Service-Token`, пагинация по `cursor` |
| `finance/SameBankProperties.java` | Конфиг `same-bank.*` (base-url, service-token, page-size) как record |
| `finance/BankDtos.java` | DTO ответа банка (`BankTransactionDto`, `BankPage`) |

**`common/` — общая инфраструктура**

| Файл | За что отвечает |
|---|---|
| `common/api/ApiError.java` | Единый формат ошибки (`code`, `message`, `details`) |
| `common/api/ApiException.java` | Исключение с HTTP-статусом и кодом ошибки |
| `common/api/GlobalExceptionHandler.java` | `@RestControllerAdvice`: валидация, нечитаемое тело, неверные данные, ошибки БД → единый `ApiError` |
| `common/application/CommandResult.java` | Результат команды (`status`, `body`) для идемпотентных операций |
| `common/application/IdempotencyService.java` | `Idempotency-Key`: advisory-lock, хэш запроса, сохранение ответа в `idempotency_records` на 24 часа, 409 при повторе ключа с другим телом |
| `common/application/BudgetVersionGuard.java` | Оптимистичная блокировка бюджета: `UPDATE ... WHERE version = ?`, 404/409 при конфликте |

### 3.4. `backend/src/main/resources/db/migration` — миграции Flyway

| Файл | Что делает |
|---|---|
| `V1__init_schema.sql` | Базовая схема: `users`, `bank_connections`, `categories`, `transaction_classification_rules`, партиционированная `transactions` (+ история категорий), `budgets`, `budget_category_allocations`, `savings_goals`, `savings_goal_contributions`, `notifications`, `push_subscriptions`, `notification_deliveries`, `audit_events`, функция обслуживания партиций |
| `V2__fix_transaction_partitions.sql` | DEFAULT-партиция и пересоздание партиций транзакций |
| `V3__add_user_role.sql` | Добавляет `users.role` |
| `V4__remove_roles.sql` | Убирает роли (в текущей модели доступа не нужны) |
| `V5__fix_bank_operation.sql` | Исправления банковских операций, таблица `bank_operation_keys` |
| `V6__fix_versions_history.sql` | Добавляет `transactions.version` для оптимистичных блокировок |
| `V7__fix_notification.sql` | Правки схемы уведомлений |
| `V8__add_idempotency_and_import_runs.sql` | Таблицы `idempotency_records` и `import_runs` |
| `V9__align_transaction_sync.sql` | Выравнивание схемы синхронизации, таблица `transaction_sync_runs` |
| `V10__budget_api.sql` | Правки под API бюджетов (`planned_income NUMERIC(23,4)`), таблица `notification_outbox` |

> Миграции **нельзя редактировать после применения** — Flyway проверяет контрольные
> суммы (`validate` в CI). Изменения оформляются новой миграцией.

### 3.5. `backend/src/test/java` — тесты

Актуально: **29 unit-классов (173 теста)** и **13 integration-классов (63 теста)**.
Итого по модулям: backend — **236** тестов (173 unit + 63 integration),
same-bank — **29**, same-notification — **10**; всего **275** Java-тестов
(212 unit/component + 63 integration).
Все тестовые классы и методы размечены Allure-аннотациями
(`@Epic`, `@Feature`, `@Story`, `@Severity`).

| Пакет | Unit-классы | Integration-классы |
|---|---|---|
| `org.example` | `ApplicationEntryPointTest` | — |
| `auth/api` | `AuthControllerTest` | — |
| `auth/application` | `AuthServiceTest` | — |
| `auth/bootstrap` | `BootstrapAccountsRunnerTest` | — |
| `auth/security` | `JwtAuthenticationFilterTest`, `JwtServiceTest` | `AuthenticationApiIntegrationTest` |
| `auth/persistence` | — | `UserRepositoryIntegrationTest` |
| `budget` | `BudgetControllerTest`, `BudgetLimitServiceTest`, `BudgetLogicTest`, `DashboardControllerTest`, `OperationClassifierTest` | `BudgetServiceIntegrationTest` |
| `common/api` | `EventCursorTest`, `GlobalExceptionHandlerTest`, `UuidDeserializerTest` | — |
| `common/application` | `IdempotencyServiceTest` | — |
| `finance` | `CategoryAssignmentServiceTest`, `GoalControllerTest`, `GoalServiceTest`, `SameBankClientTest`, `SyncControllerTest`, `SyncSchedulerTest`, `TransactionControllerTest`, `TransactionDtosTest`, `TransactionImportServiceTest`, `TransactionQueryServiceTest`, `TransactionSyncServiceTest`, `TransactionValidatorTest` | `BudgetFlowIntegrationTest`, `GoalApiIntegrationTest`, `GoalServiceIntegrationTest`, `GoalServiceRaceIntegrationTest`, `HistoryRepositoryIntegrationTest`, `TransactionQueryIntegrationTest`, `TransactionSyncIntegrationTest`, `TransactionSyncRepositoryIntegrationTest` |
| `notification` | `NotificationTest`, `PushWorkerTest` | `NotificationRepositoryIntegrationTest` |
| `migration` | — | `FlywayMigrationIntegrationTest` |
| `support` | — | `PostgresIntegrationTest` — база Testcontainers |

Unit-тесты запускаются задачей `test`, интеграционные — тегом `integration` и задачей
`integrationTest` (см. раздел 6). Тестовый контроллер
`org.test.support.ForbiddenTestController` используется только в
`AuthenticationApiIntegrationTest` для проверки обработки `AccessDeniedException`.

### 3.6. `same-bank/`, `postman/`, `docs/`, `api-contract/`, `QA art/`

**`same-bank/`** — эмулятор банка:

| Файл | Назначение |
|---|---|
| `SameBankApplication.java` | Точка входа, порт 8081 |
| `BankController.java` | `GET /v1/users/{externalUserId}/transactions` (месяц, курсор, limit 1..200), `POST /test/users/{externalUserId}/transactions` |
| `BankStore.java` | In-memory хранилище демо-данных: `ext-user-1` (120 операций), `ext-user-empty`, `ext-user-invalid` |
| `BankModels.java` | Модели операций и страниц |
| `ServiceTokenFilter.java` | Проверка `X-Service-Token` |
| `OpenApiConfig.java` | Настройка springdoc для эмулятора |
| `build.gradle`, `settings.gradle`, `Dockerfile` | Сборка модуля как самостоятельного проекта |
| `BankStoreTest.java` | Unit-тесты хранилища: пагинация, курсоры, фильтры, fault |
| `BankControllerTest.java` | Валидация запроса и QA-инъекция сбоев |
| `ServiceTokenFilterTest.java` | Проверка `X-Service-Token` и публичных endpoint |
| `OpenApiConfigTest.java` | Security scheme `serviceToken` |
| `SameBankApplicationTest.java` | Точка входа и запуск приложения |
| `src/main/resources/application.yml` | Порт и `SAME_BANK_SERVICE_TOKEN` |

**`same-notification/`** — сервис push-уведомлений:

| Файл | Назначение |
|---|---|
| `NotifierApplication.java` | Точка входа, порт 8082 |
| `PushController.java` | `POST /v1/push-notifications`, `GET /test/delivered`: Bearer-токен, 503/400-сценарии, идемпотентность |
| `PushControllerTest.java` | Unit-тесты Push API и граничных значений |
| `NotifierApplicationTest.java` | Точка входа и запуск приложения |
| `src/main/resources/application.yml` | Порт и `notification.service-token` |

**`postman/`** — QA-стенд API-тестов:

| Файл | Назначение |
|---|---|
| `01_RUN_SYSTEM.md` | Ручной запуск: окружение, `.env`, порядок коллекций, импорт в Postman |
| `02_TEST_DATA_SETUP.md` | Ручная SQL-подготовка данных |
| `03_AUTOMATION.md` | Описание автоматизации (SQL → newman → отчёты) и CI |
| `FinanceApp_Local.postman_environment.json` | Базовое окружение (`baseUrl`, `login`, `password`, `token`, `connectionId`, …) |
| `collections/00_…23_…` | 24 коллекции; порядок задаётся числовым префиксом, состояние (`token`, `goalId`, `budgetId`, `transactionId`) передаётся между коллекциями |
| `sql/00_prepare_dataset.sql` | Идемпотентная подготовка данных: bootstrap-пользователь, 2 категории, подключение `SAME_BANK` |
| `sql/01_verify_dataset.sql` | Read-only проверка предусловий (падает, если набор не готов) |
| `sql/02_reset_qa_data.sql` | Сброс QA-бюджетов и QA-целей для повторного прогона |
| `scripts/qa-run.mjs` | Оркестратор: `ci` → `dataset` → `test` → `report`; CLI с опциями `--reset`, `--only`, `--skip`, `--db-mode` и др. |
| `scripts/check-collections.mjs` | Статическая проверка скриптов коллекций (синтаксис, зарезервированные имена) |
| `scripts/lib/newman-report.mjs` | HTML / Markdown / JUnit отчёты |
| `scripts/lib/collection-check.mjs` | Логика проверки коллекций |
| `scripts/lib/checklist.mjs` | Генератор `QA art/Postman_Checklist.md` |
| `package.json` | npm-скрипты (`ci`, `qa`, `qa:dataset`, `qa:test`, `qa:report`, `qa:list`, `check:collections`, `checklist`), newman 6.2.3 |
| `.scan.mjs`, `.scan2.mjs`, `.mock-goals.mjs` | Отладочные скрипты (синтаксис коллекций, mock-сервер целей). В пайплайне не участвуют |

**`docs/`**:

| Файл | Назначение |
|---|---|
| `PROJECT_GUIDE.md` | Этот документ |
| `api/contracts.md` | Проектные контракты и границы модулей (design-first, UC-01…UC-16) |
| `api/client-api.openapi.yaml` | Проектная спецификация Client API (OpenAPI 3.1) |
| `api/same-bank.openapi.yaml` | Проектная спецификация банковского API |
| `api/same-notification.openapi.yaml` | Проектная спецификация сервиса уведомлений |
| `api/swagger.html` | Офлайн-просмотрщик всех трёх спецификаций в одном файле |

**`api-contract/`**:

| Файл | Назначение |
|---|---|
| `openapi.yaml` | Ранний контракт (`0.1.0`, префикс `/api`, категории/транзакции/цели). **Не соответствует** реализованным маршрутам `/v1/...` — используйте как исторический артефакт |
| `index.html` | Swagger UI для этого файла |
| `Dockerfile` | nginx-образ для порта 8090 |

**`QA art/`**:

| Файл | Назначение |
|---|---|
| `Test-Strategy.md` | Стратегия тестирования |
| `Test-Cases.md` | Тест-кейсы |
| `Postman_Checklist.md` | Чек-лист API/SQL/CI (генерируется из коллекций) |
| `DB_flywayV1_report.md` | Отчёт по схеме БД и миграциям |

### 3.7. `.github/workflows/`

| Workflow | Когда | Что делает |
|---|---|---|
| `ci.yml` | `push`, PR в `main`/`develop`, вручную | JDK 25 → `./gradlew clean build --continue`: `test` + `integrationTest` (backend) всех трёх модулей выполняются по одному разу, `check` включает блокирующую `jacocoTestCoverageVerification` (80% по пяти счётчикам) → всегда `jacocoTestReport` + `allureReport` (без повторного запуска тестов) → публикует JaCoCo, Allure HTML/raw results, JUnit XML и HTML-отчёты тестов всех модулей |
| `db-migration.yml` | PR/`push` при изменении миграций или `docker-compose.db.yml` | `flyway migrate` (дважды), `validate`, проверка обнаружения изменённой миграции, проверки ограничений БД, покрытие партициями |
| `postman-newman.yml` | `push`, PR, вручную | Node 22 → `npm ci` → `npm run check:collections` → `.env` из `.env.example` с генерацией JWT → `docker compose up -d --build --wait` → `node scripts/qa-run.mjs run --reset` → публикация отчёта |

---

## 4. Генерация `.env`

`.env` лежит в корне, читается Docker Compose автоматически и **не попадает в git**
(`.gitignore`: `.env`, `.env.*`, исключение — `.env.example`).

### 4.1. Быстрый путь (автоматический)

Самый простой способ — запустить локальное воспроизведение CI: если `.env` нет,
скрипт скопирует `.env.example` и заменит в копии только `JWT_SECRET_BASE64` на
сгенерированный (32 случайных байта). Существующий `.env` не изменяется.

```powershell
cd postman
npm install
npm run ci
```

### 4.2. Ручной путь

**Шаг 1. Создать файл из шаблона**

```powershell
Copy-Item .env.example .env     # PowerShell
```

```bash
cp .env.example .env            # bash / Git Bash
```

**Шаг 2. Сгенерировать секрет JWT (≥ 32 байта)**

`JwtService` использует HS256, поэтому после Base64-декодирования ключ должен быть
не короче 32 байт. Значение `jkhjhg*********` из `.env.example` — заглушка, её
использовать нельзя.

```powershell
# PowerShell 5.1 и 7 (криптостойкий ГПСЧ)
$b = New-Object byte[] 32
$rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
$rng.GetBytes($b)
[Convert]::ToBase64String($b)
```

```bash
# Git Bash / Linux / macOS
openssl rand -base64 32
```

```powershell
# Node.js (кросс-платформенно)
node -e "console.log(require('crypto').randomBytes(32).toString('base64'))"
```

Полученную строку подставьте в `.env`:

```dotenv
JWT_SECRET_BASE64=<вставьте_сгенерированное_значение>
```

> `openssl rand -base64 24` даёт только 24 байта — приложение упадёт на проверке
> ключа. Нужно минимум 32.

**Шаг 3. Проверить остальные значения**

Обязательные для запуска через compose: `POSTGRES_DB`, `POSTGRES_USER`,
`POSTGRES_PASSWORD`, `JWT_SECRET_BASE64`, `SAME_BANK_SERVICE_TOKEN`
(compose падает с сообщением `set ... in .env`, если их нет).

**Шаг 4. Проверить, что compose видит файл**

```powershell
docker compose config --quiet
```

### 4.3. Переменные `.env`

| Переменная | Назначение | Если не задана |
|---|---|---|
| `POSTGRES_DB` | Имя БД | compose требует явно |
| `POSTGRES_USER` | Роль БД | compose требует явно |
| `POSTGRES_PASSWORD` | Пароль БД | compose требует явно |
| `TZ` | Часовой пояс контейнеров | `Europe/Moscow` |
| `BACKEND_PORT` | Хост-порт backend | `8080` |
| `SAME_BANK_PORT` | Хост-порт эмулятора банка | `8081` |
| `SWAGGER_PORT` | Хост-порт статического Swagger | `8090` |
| `PGADMIN_PORT` | Хост-порт pgAdmin | `5050` |
| `PGADMIN_EMAIL`, `PGADMIN_PASSWORD` | Учётка pgAdmin (профиль `tools`) | compose требует явно |
| `JWT_SECRET_BASE64` | Ключ подписи JWT (≥ 32 байта после декодирования) | backend не стартует (в `application.yml` нет значения по умолчанию) |
| `JWT_ISSUER` | `iss` в токене | `very-smart-budget` |
| `JWT_EXPIRATION_SECONDS` | Время жизни access-токена, сек | `900` |
| `SPRING_PROFILES_ACTIVE` | Профиль Spring | `default`; для bootstrap-пользователя нужен **`local`** |
| `APP_BOOTSTRAP_ENABLED` | Создавать пользователя при старте | `false` |
| `APP_BOOTSTRAP_USER_EMAIL` | Email bootstrap-пользователя | пусто |
| `APP_BOOTSTRAP_USER_PASSWORD` | Пароль (12–72 байта UTF-8) | пусто |
| `SAME_BANK_SERVICE_TOKEN` | Общий токен backend ↔ Same Bank (`X-Service-Token`) | `dev-same-bank-token` |
| `SYNC_CRON` | Cron автоматической синхронизации | `0 0 * * * *` |

### 4.4. Bootstrap-пользователь

Нужен для входа в API и для Postman-тестов. Создаётся **только** при одновременном
выполнении условий:

- `SPRING_PROFILES_ACTIVE=local` (`BootstrapAccountsRunner` помечен `@Profile("local")`);
- `APP_BOOTSTRAP_ENABLED=true`;
- заданы `APP_BOOTSTRAP_USER_EMAIL` и `APP_BOOTSTRAP_USER_PASSWORD`;
- пароль — минимум 12 символов и не более 72 байт UTF-8.

Пользователь создаётся один раз; повторный старт с другим паролем **не обновит**
существующую учётную запись.

### 4.5. Переменные для нативного запуска (без Docker-образа backend)

`application.yml` читает их напрямую, минуя compose:

| Переменная | Значение по умолчанию | Комментарий |
|---|---|---|
| `SERVER_PORT` | `8080` | Порт backend |
| `DB_URL` (или `SPRING_DATASOURCE_URL`) | `jdbc:postgresql://localhost:5432/smart_budget` | Для `docker-compose.db.yml` — порт `5433` |
| `DB_USERNAME` / `DB_PASSWORD` | `smart_budget` / `local_dev_password` | Должны совпадать с `.env` |
| `SAME_BANK_BASE_URL` | `http://localhost:8081` | Адрес эмулятора |
| `SAME_BANK_SERVICE_TOKEN` | `dev-same-bank-token` | Должен совпадать с токеном Same Bank |

---

## 5. Запуск проекта

### 5.1. Весь стек в Docker (рекомендуется)

```powershell
Copy-Item .env.example .env      # один раз, затем впишите JWT_SECRET_BASE64
docker compose up -d --build
docker compose ps
```

Ожидаемо: `postgres`, `same-bank`, `backend` — `healthy`; `partition-maintainer` —
`running`; `swagger` — `running`.

| Что | Адрес |
|---|---|
| Backend (API) | http://localhost:8080 |
| Health backend | http://localhost:8080/actuator/health |
| Same Bank | http://localhost:8081 |
| Health Same Bank | http://localhost:8081/actuator/health |
| Swagger (статический контракт) | http://localhost:8090 |
| pgAdmin (профиль `tools`) | http://localhost:5050 |

Логи и остановка:

```powershell
docker compose logs -f backend
docker compose logs --tail=200 postgres
docker compose down          # остановить, данные БД сохранить
docker compose down -v       # остановить и удалить volume БД (данные пропадут)
```

pgAdmin:

```powershell
docker compose --profile tools up -d pgadmin
```

### 5.2. Только база

```powershell
docker compose up -d postgres
```

Порт `5432` наружу **не публикуется** — backend ходит к `postgres:5432` внутри
Docker-сети. Для подключения с хоста (DBeaver, `psql`) используйте отдельный
compose-файл:

```powershell
docker compose -f docker-compose.db.yml up -d postgres
# host: localhost, port: 5433, db/user: smart_budget, password: из .env
```

### 5.3. Только Swagger

```powershell
docker compose up -d --build swagger
# http://localhost:8090/
```

### 5.4. Нативный запуск (IDE / Gradle)

1. Поднять БД с публикацией порта:

```powershell
docker compose -f docker-compose.db.yml up -d postgres
```

2. Задать переменные (PowerShell):

```powershell
$env:DB_URL="jdbc:postgresql://localhost:5433/smart_budget"
$env:DB_USERNAME="smart_budget"
$env:DB_PASSWORD="<пароль из .env>"
$env:JWT_SECRET_BASE64="<сгенерированный ключ>"
$env:SPRING_PROFILES_ACTIVE="local"
$env:APP_BOOTSTRAP_ENABLED="true"
$env:APP_BOOTSTRAP_USER_EMAIL="admin@example.com"
$env:APP_BOOTSTRAP_USER_PASSWORD="AdminPassword123!"
```

3. Запустить приложения (в двух терминалах):

```powershell
.\gradlew.bat :same-bank:bootRun
.\gradlew.bat :backend:bootRun
```

Схему БД создаст Flyway при старте backend. Альтернатива — запуск
`FinanceApplication` / `SameBankApplication` из IntelliJ IDEA с теми же
переменными окружения.

---

## 6. Тесты

### 6.1. unit-тесты (без Docker)

Задача `test` в root-проекте прогоняет unit-тесты всех трёх модулей; в `backend` она
**исключает** тесты с тегом `integration` (они идут отдельной задачей).

```powershell
.\gradlew.bat test                    # все три модуля
.\gradlew.bat :backend:test           # только backend
.\gradlew.bat :same-bank:test         # только same-bank
.\gradlew.bat :same-notification:test # только same-notification
```

Один класс / один метод:

```powershell
.\gradlew.bat :backend:test --tests "org.example.auth.application.AuthServiceTest"
.\gradlew.bat :backend:test --tests "*TransactionValidatorTest"
```

После прогона автоматически строится отчёт JaCoCo (`finalizedBy jacocoTestReport`).

### 6.2. Интеграционные тесты (Testcontainers + Docker)

Тесты с `@Tag("integration")` обычно наследуются от `PostgresIntegrationTest`:
один временный контейнер `postgres:16-alpine` на JVM, схема создаётся Flyway.
`BudgetFlowIntegrationTest` поднимает собственный контейнер (или использует
внешнюю БД, если задан `BUDGET_TEST_DB_URL`).

```powershell
.\gradlew.bat integrationTest
```

Требуется запущенный Docker. Образ `postgres:16-alpine` должен быть доступен
локально или скачивается при первом запуске.

### 6.3. Всё вместе + отчёты покрытия

```powershell
.\gradlew.bat coverage
```

Задача `coverage` запускает все тесты, строит отчёты и проверяет пороги. В `backend`
отчёт объединяет `test.exec` и `integrationTest.exec`.

Проверка порогов:

```powershell
.\gradlew.bat jacocoTestCoverageVerification
```

Для всех трёх модулей действуют единые правила: **INSTRUCTION, BRANCH, LINE, METHOD,
CLASS — не ниже 80%** (`minimum = 0.80`), `violationRules { failOnViolation = true }`.
Нарушение любого порога останавливает сборку. Задача `check` каждого модуля зависит от
`jacocoTestCoverageVerification`, поэтому `clean build` включает проверку покрытия.

Актуально:

- backend — **100%** instruction (7777/7777), branch (514/514), line (1416/1416),
  method (336/336), class (111/111) по объединённым unit + integration данным;
- same-bank — **100%** instruction (823/823), branch (72/72), line (132/132),
  method (30/30), class (10/10);
- same-notification — **100%** instruction (156/156), branch (12/12), line (25/25),
  method (9/9), class (5/5);
- всего 275 Java-тестов: backend 236 (173 unit + 63 integration), same-bank 29,
  same-notification 10; из них 212 unit/component и 63 integration.

Это фактические показатели по результатам тестов; минимальные пороги — **80%**.

Отдельно:

```powershell
.\gradlew.bat jacocoTestReport
```

### 6.4. Allure-отчёт

```powershell
.\gradlew.bat allureReport
```

Отчёт собирается как **один HTML-файл** (`singleFile = true`), чтобы его можно
было открыть из `file://` без веб-сервера:

- `backend/build/reports/allure-report/allureReport/index.html`
- `same-bank/build/reports/allure-report/allureReport/index.html`
- `same-notification/build/reports/allure-report/allureReport/index.html`

Сырые результаты Allure находятся в `<module>/build/allure-results/`.

### 6.5. Полная сборка (как в CI)

```powershell
.\gradlew.bat clean build          # сборка + unit/integration + проверка покрытия
.\gradlew.bat jacocoTestReport
.\gradlew.bat allureReport
```

`clean build` запускает `test` и `integrationTest` всех модулей один раз: в `backend`
`check` → `jacocoTestCoverageVerification` → `test` + `integrationTest`, в `same-bank`
и `same-notification` — `check` → `jacocoTestCoverageVerification` → `test`.
Повторный отдельный запуск `integrationTest` после `clean build` не нужен.

### 6.6. API-тесты Postman / newman

Стек должен быть поднят (`postgres`, `same-bank`, `same-notification`, `backend`) и bootstrap-пользователь
создан — кроме варианта `npm run ci`, который поднимает стек сам.

```powershell
cd postman
npm install

npm run ci                 # .env + docker compose up --wait + dataset + коллекции + отчёт
npm run qa -- --reset      # стек уже поднят: dataset + коллекции + отчёт
npm run check:collections  # только статическая проверка коллекций
```

Полезные команды оркестратора:

```powershell
node scripts/qa-run.mjs list
node scripts/qa-run.mjs dataset
node scripts/qa-run.mjs test
node scripts/qa-run.mjs report
node scripts/qa-run.mjs run --only 00,01,02
node scripts/qa-run.mjs run --fail-fast
node scripts/qa-run.mjs run --db-mode host --psql "C:\Program Files\PostgreSQL\16\bin\psql.exe"
```

Коллекции (24 штуки) запускаются строго по номерам `00 → 23`: каждая следующая использует
переменные, записанные предыдущей. Полный список и зависимости — в
[`postman/01_RUN_SYSTEM.md`](../postman/01_RUN_SYSTEM.md).

### 6.7. Ручной прогон в Postman

1. Импортировать `postman/FinanceApp_Local.postman_environment.json`.
2. Импортировать все файлы из `postman/collections/`.
3. Выбрать окружение «Finance App — local».
4. Подставить `password` (из `.env`), `sameBankToken` (= `SAME_BANK_SERVICE_TOKEN`),
   `connectionId` (UUID из `bank_connections`, выдаёт `sql/00_prepare_dataset.sql`).
5. Первой выполнить коллекцию `01 — POST /v1/auth/login` — она сохранит `token`.

---

## 7. Артефакты и отчёты

| Артефакт | Путь |
|---|---|
| JUnit XML (unit/integration) | `backend/build/test-results/test/*.xml`, `backend/build/test-results/integrationTest/*.xml`, `same-bank/build/test-results/test/*.xml`, `same-notification/build/test-results/test/*.xml` |
| HTML-отчёт тестов | `backend/build/reports/tests/test/index.html`, `backend/build/reports/tests/integrationTest/index.html`, `same-bank/build/reports/tests/test/index.html`, `same-notification/build/reports/tests/test/index.html` |
| JaCoCo HTML / XML | `<module>/build/reports/jacoco/test/html/index.html`, `<module>/build/reports/jacoco/test/jacocoTestReport.xml` (`module` — backend, same-bank, same-notification) |
| Allure (single-file) | `backend/build/reports/allure-report/allureReport/index.html`, `same-bank/build/reports/allure-report/allureReport/index.html`, `same-notification/build/reports/allure-report/allureReport/index.html` |
| Allure raw results | `<module>/build/allure-results/` |
| Newman-отчёт | `postman/reports/run-<UTC-время>/`: `report.html`, `report.md`, `junit.xml`, `summary.md`, `result.json`, `raw/` |

`postman/node_modules/` и `postman/reports/` в git не попадают.

---

## 8. CI на GitHub Actions

| Workflow | Триггер | Ключевые шаги |
|---|---|---|
| `ci.yml` | любой `push`, PR в `main`/`develop` | JDK 25 → `./gradlew clean build --continue` (все unit/integration-тесты по одному разу и блокирующая проверка покрытия во всех модулях) → при необходимости `jacocoTestReport` + `allureReport` без повторного запуска тестов → артефакты JaCoCo, Allure HTML/raw, JUnit XML и HTML-отчётов тестов |
| `db-migration.yml` | изменения в `db/migration/**` или `docker-compose.db.yml` | `migrate` ×2, `validate`, проверка обнаружения изменённой миграции, проверки ограничений, партиции |
| `postman-newman.yml` | `push`, PR, `workflow_dispatch` | Node 22 → `npm ci` → проверка коллекций → `.env` + JWT → `docker compose up --wait` → `qa-run.mjs run --reset --push-test --scheduler-test` (все 24 коллекции 00 → 23) → отчёт |

Локальный аналог полного CI — `npm run ci` в каталоге `postman`.

Порядок просмотра артефактов в GitHub Actions (вкладка `Artifacts` запуска):

1. `jacoco-reports` → `backend/…/html/index.html`, `same-bank/…/html/index.html`,
   `same-notification/…/html/index.html` и XML-отчёты;
2. `allure-reports` → `build/allure-artifacts/backend-allure.html`,
   `same-bank-allure.html`, `same-notification-allure.html` и каталоги `allure-results`;
3. `junit-xml` → JUnit XML unit- и integration-тестов;
4. `java-test-results` → HTML-отчёты тестов;
5. в workflow `Postman E2E` — `postman-newman-report` → `report.html` / `junit.xml`.

Все Java-артефакты загружаются с `if: always()`, поэтому остаются доступными при
падении тестов или проверки покрытия.

---

## 9. Типовые проблемы

| Симптом | Причина и решение |
|---|---|
| `Unsupported class file major version` / сборка падает на toolchain | Запуск на JDK ≠ 25. Установите JDK 25 и проверьте `java -version`; либо собирайте в Docker |
| `set POSTGRES_DB in .env` и аналогичные | Нет `.env` или не заполнены обязательные переменные — `Copy-Item .env.example .env` |
| Backend не стартует: `JWT_SECRET_BASE64` пуст | В `application.yml` у ключа нет значения по умолчанию; задайте ≥ 32 байта |
| `password authentication failed for user "smart_budget"` | Volume БД создан со старым паролем. Либо синхронизируйте пароль, либо `docker compose down -v` (удалит данные). `qa-run.mjs` умеет синхронизировать пароль сам |
| Bootstrap-пользователь не создан | Нужны `SPRING_PROFILES_ACTIVE=local` **и** `APP_BOOTSTRAP_ENABLED=true`; пароль 12–72 байта. Уже существующий пользователь не перезаписывается |
| `401` на все запросы, кроме логина | Публичны только `POST /v1/auth/login` и `GET /actuator/health`; остальное — с `Authorization: Bearer <token>` |
| Swagger UI на `/swagger-ui/index.html` отдаёт 401 | Spring Security закрывает springdoc-эндпоинты. Открывайте статический Swagger на `http://localhost:8090` |
| `integrationTest` падает на старте | Не запущен Docker Desktop или нет образа `postgres:16-alpine` |
| Unit-тесты падают с `Could not self-attach to current VM` (Mockito) | Ограничение окружения (JDK/контейнер), не код проекта: запустите тесты в CI или в обычном окружении |
| `Порт уже занят` | Измените `BACKEND_PORT` / `SAME_BANK_PORT` / `SWAGGER_PORT` в `.env` |
| Повторный прогон Postman падает на бюджете/цели | Нужен сброс: `npm run qa -- --reset` (`sql/02_reset_qa_data.sql`) |
| Коллекции падают на `connectionId` | Не выполнен `sql/00_prepare_dataset.sql`; запустите `npm run qa:dataset` |
| Flyway `validate` в CI ругается на checksum | Изменена уже применённая миграция — откатите правку и создайте новую `V…` |

---

## 10. Связанные документы

- [`README.md`](../README.md) — общее описание проекта и команда.
- [`postman/01_RUN_SYSTEM.md`](../postman/01_RUN_SYSTEM.md) — ручной запуск и порядок коллекций.
- [`postman/02_TEST_DATA_SETUP.md`](../postman/02_TEST_DATA_SETUP.md) — ручная SQL-подготовка данных.
- [`postman/03_AUTOMATION.md`](../postman/03_AUTOMATION.md) — автоматизация newman и отчёты.
- [`docs/api/contracts.md`](api/contracts.md) — проектные контракты и границы модулей.
- [`QA art/Test-Strategy.md`](../QA%20art/Test-Strategy.md) — стратегия тестирования.
- [`QA art/Test-Cases.md`](../QA%20art/Test-Cases.md) — тест-кейсы.
