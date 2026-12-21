# Инструкция по запуску и подготовке окружения

## 1. Область применения

Инструкция подготовлена по исходникам ветки `featue/goals` репозитория `Real-krol-code/very-smart-budget`. Ветка указана именно с таким написанием (`featue`, без второго `r`); перед прогоном проверьте, что локально выбрана эта ветка и commit совпадает с тем, который вы тестируете.

Система состоит из:

- PostgreSQL 16 — хранилище backend;
- `same-bank` — отдельный эмулятор банковского API на порту 8081;
- `backend` — Spring Boot API на порту 8080;
- `swagger` — статическая документация/контракт на порту 8090;
- необязательный pgAdmin — профиль `tools`, порт 5050.

Для Postman системных тестов нужны PostgreSQL, Same Bank и backend. Swagger и pgAdmin необязательны.

## 2. Требования к компьютеру

- Windows 11 и Docker Desktop с включённым Linux engine / WSL 2;
- Git;
- Postman;
- Java 25 и Gradle 9.2 — только если backend / Same Bank запускаются не через Docker. В Docker-образах используется JDK/JRE 25;
- свободные локальные порты 8080, 8081, 8090; для pgAdmin — 5050.

Проверка:

```powershell
docker --version
docker compose version
git --version
```

Для нативного запуска:

```powershell
java -version
```

Ветка использует Java toolchain 25. Запуск на Java 17/21 не соответствует настройке проекта.

## 3. Получение правильной ветки

```powershell
git clone https://github.com/Real-krol-code/very-smart-budget.git
cd very-smart-budget
git fetch origin
git switch featue/goals
git pull origin featue/goals
git rev-parse --short HEAD
```

Если репозиторий уже клонирован, достаточно `git fetch`, `git switch` и `git pull`. Сохраните вывод `git rev-parse --short HEAD` в отчёте прогона.

## 4. Подготовка `.env`

В корне репозитория создайте `.env` на основе `.env.example`:

```powershell
Copy-Item .env.example .env
```

Сгенерируйте секрет JWT длиной **не менее 32 случайных байт**. Из-за требования HMAC SHA-256 в `JwtService` ключ после Base64-декодирования должен быть минимум 256 бит.

В Git Bash:

```bash
openssl rand -base64 32
```

Не используйте `openssl rand -base64 24`: 24 байта недостаточно для HS256. Не оставляйте замаскированный пример из `.env.example`.

Пример содержимого `.env` для локального QA (замените пароли и JWT-ключ своими значениями):

```dotenv
POSTGRES_DB=smart_budget
POSTGRES_USER=smart_budget
POSTGRES_PASSWORD=CHANGE_ME_DB_PASSWORD
TZ=Europe/Amsterdam

BACKEND_PORT=8080
SAME_BANK_PORT=8081
SWAGGER_PORT=8090
PGADMIN_PORT=5050
PGADMIN_EMAIL=qa@example.com
PGADMIN_PASSWORD=CHANGE_ME_PGADMIN_PASSWORD

JWT_SECRET_BASE64=PASTE_OUTPUT_OF_openssl_rand_base64_32
JWT_ISSUER=very-smart-budget
JWT_EXPIRATION_SECONDS=3600
APP_BOOTSTRAP_ENABLED=true
APP_BOOTSTRAP_USER_EMAIL=qa@example.com
APP_BOOTSTRAP_USER_PASSWORD=CHANGE_ME_QA_PASSWORD_12_CHARS_MIN

SAME_BANK_SERVICE_TOKEN=dev-same-bank-token-123
SYNC_CRON=0 0 * * * *
SPRING_PROFILES_ACTIVE=local
```

Ограничения пароля bootstrap-пользователя из кода: минимум 12 символов и максимум 72 байта UTF-8. Используйте латиницу, цифры и спецсимволы, не менее 12 символов.

**Критически важно:** `BootstrapAccountsRunner` помечен `@Profile("local")`. Поэтому `APP_BOOTSTRAP_ENABLED=true` само по себе недостаточно — нужен `SPRING_PROFILES_ACTIVE=local`. В `.env.example` эта строка уже есть: при копировании примера не удаляйте её. Runner создаёт пользователя только если его email ещё не существует; смена пароля в `.env` не обновит уже созданную учётную запись.

Одинаковое значение `SAME_BANK_SERVICE_TOKEN` должно передаваться и Same Bank, и backend. Это обеспечивает корректную авторизацию backend → Same Bank.

## 5. Запуск через Docker Compose (рекомендуемый способ)

Из корня репозитория:

```powershell
docker compose config
docker compose up -d --build
```

Проверьте контейнеры:

```powershell
docker compose ps
```

Ожидайте, что `postgres`, `same-bank` и `backend` имеют состояние `running`/`healthy`. `partition-maintainer` — вспомогательный сервис БД. Если backend не поднялся, смотрите журналы:

```powershell
docker compose logs --tail=200 postgres
docker compose logs --tail=200 same-bank
docker compose logs --tail=300 backend
```

Проверка доступности в PowerShell:

```powershell
Invoke-RestMethod http://localhost:8080/actuator/health
Invoke-RestMethod http://localhost:8081/actuator/health
```

Оба ответа должны содержать `status = UP`.

Swagger интерфейс, если нужен: `http://localhost:8090/`. Текущий `api-contract/openapi.yaml` расходится с фактически реализованными контроллерами этой ветки — не используйте его как источник маршрутов/DTO для Postman. Коллекции в этом QA-комплекте построены по коду.

## 6. Проверка миграций PostgreSQL

Flyway включён в `backend/src/main/resources/application.yml`; миграции находятся в `backend/src/main/resources/db/migration`. В текущей ветке присутствуют V1–V10. Backend при старте должен выполнить миграции.

Проверить контейнер и миграции:

```powershell
docker compose exec postgres psql -U smart_budget -d smart_budget -c "SELECT installed_rank, version, description, success FROM flyway_schema_history ORDER BY installed_rank;"
```

Если Flyway не завершил миграции, системное тестирование API начинать нельзя. Не удаляйте volume БД, если важно сохранить тестовые данные.

## 7. Подготовка тестовых данных

В текущем API отсутствуют маршруты создания категорий и банковского подключения. Поэтому часть предусловий нужно создать напрямую в PostgreSQL. Выполните SQL из `02_TEST_DATA_SETUP.md` после успешного старта и bootstrap пользователя.

SQL создаёт две активные пользовательские категории расходов и активное тестовое подключение Same Bank к демо-пользователю `ext-user-1`. Он не меняет исходный код.

Сохраните выданный UUID `bank_connections.id` и внесите его в Postman Environment в переменную `connectionId`.
Автоматический прогон (см. [`03_AUTOMATION.md`](03_AUTOMATION.md)) делает это сам: SQL выполняется
скриптом, а `connectionId` подставляется в рабочее окружение прогона.

Same Bank при старте наполняет in-memory хранилище демоданными: `ext-user-1` — 120 операций за текущий UTC-месяц, `ext-user-empty` — пустой пользователь, `ext-user-invalid` — небольшой набор валидных и невалидных данных. Эти записи хранятся в памяти и сбрасываются при перезапуске контейнера Same Bank.

## 8. Импорт Postman-окружения и коллекций

1. Откройте Postman → **Import**.
2. Импортируйте `postman/FinanceApp_Local.postman_environment.json`.
3. Импортируйте все файлы из `postman/collections/`.
4. Выберите окружение `Finance App — local`.
5. В переменную `password` внесите пароль bootstrap-пользователя из `.env`.
6. В переменную `sameBankToken` внесите точное значение `SAME_BANK_SERVICE_TOKEN` из `.env`.
7. В `connectionId` вставьте UUID, полученный при SQL-подготовке.
8. Откройте коллекцию `01 — POST /v1/auth/login` и выполните её первой. Успешный сценарий сохранит JWT в `token`.

JWT имеет время жизни из `JWT_EXPIRATION_SECONDS`. Если токен истёк во время длительного прогона, повторите login и продолжите.

## 9. Рекомендуемая последовательность системного прогона

Коллекции пронумерованы файлами `00_…`–`23_…`, и запускать их нужно строго по возрастанию номера:
каждая следующая использует переменные (`token`, `goalId`, `transactionId`, `budgetId`), которые
записала предыдущая.

| № | Коллекция | Зависимость |
|---:|---|---|
| 00 | `00 — Health check (Backend + Same Bank)` | стек поднят |
| 01 | `01 — POST /v1/auth/login` | bootstrap-пользователь; сохраняет `token` |
| 02 | `02 — GET /v1/auth/me` | `token` |
| 03 | `03 — GET /v1/categories` | сохраняет `firstCategoryId`, `secondCategoryId` |
| 04 | `04 — POST /v1/goals` | сохраняет `goalId` |
| 05 | `05 — GET /v1/goals` | — |
| 06 | `06 — GET /v1/goals/{goalId}` | `goalId` |
| 07 | `07 — POST /v1/goals/{goalId}/contributions` | `goalId`; завершает цель |
| 08 | `08 — POST /v1/sync/bank-connections/{connectionId}` | `connectionId` из SQL; импортирует 120 demo-операций |
| 09 | `09 — GET /v1/transactions` | данные после 08; сохраняет `transactionId`, `transactionVersion` |
| 10 | `10 — GET /v1/transactions/{transactionId}` | `transactionId` |
| 11 | `11 — PUT /v1/transactions/{transactionId}/category` | две категории, `transactionVersion` |
| 12 | `12 — POST /v1/budgets` | две категории; сохраняет `budgetId`, `budgetVersion` |
| 13 | `13 — GET /v1/budgets/{budgetId}` | `budgetId` |
| 14 | `14 — PUT /v1/budgets/{budgetId}` | `budgetId`, `budgetVersion` |
| 15 | `15 — GET Same Bank /v1/clients/{clientId}/users/{externalUserId}/transactions` | Same Bank доступен, `sameBankClientId` задан |
| 16 | `16 — POST Same Bank /test/clients/{clientId}/users/{externalUserId}/transactions` | Same Bank доступен, `sameBankClientId` задан |
| 17 | `17 — GET /v1/dashboard` | выделенный месяц `2030-01` из `03_prepare_scenarios.sql` |
| 18 | `18 — GET /v1/notifications` | фикстуры уведомлений `2030-02`, второй пользователь |
| 19 | `19 — Уведомления при достижении лимитов бюджета` | бюджет и операции `2030-03` |
| 20 | `20 — Автоматическая классификация операций` | правила и операции `2030-04` |
| 21 | `21 — GET /v1/transactions/{transactionId}/history` | операции `2030-05` |
| 22 | `22 — Same Notification Service (push)` | `same-notification` в compose, `--push-test` (qa-run сам сбрасывает сервис) |
| 23 | `23 — Планировщик синхронизации` | `--scheduler-test` (qa-run сам включает `SYNC_CRON=*/10` на время коллекции 23) |

Коллекция 07 завершает цель и переводит её в `ACHIEVED`. Перед повторным прогоном создайте новую цель
(повторно выполните 04) и используйте новый `goalId`; проще запускать полный `qa-run run --reset`.

Коллекция 12 создаёт бюджет на текущий месяц. Повторный запуск требует удалить предыдущий QA-бюджет
через SQL из `02_TEST_DATA_SETUP.md` (или выполнить автоматический сброс, см. ниже).

Коллекции 17–23 используют данные, которые создаёт `postman/sql/03_prepare_scenarios.sql`.
Автоматический прогон выполняет его сам; при ручном запуске выполните SQL и заполните
`connectionId`/`invalidConnectionId`. Для коллекций 22 и 23 нужен запущенный через docker compose
стек и соответствующие флаги `--push-test`/`--scheduler-test`; необходимое состояние сервисов
qa-run переключает сам. См. [`README.md`](README.md), разделы 8–9.

Все шаги вместе выполняет автоматический прогон — см. [`03_AUTOMATION.md`](03_AUTOMATION.md).
Если нужен полный цикл «как в CI» (проверить/создать `.env`, поднять стек, прогнать и собрать отчёт):

```powershell
cd postman
npm install
npm run ci
```

Без Docker-обвязки (стек уже поднят): `npm run qa -- --reset`.

Прогон сам готовит SQL-набор данных, подставляет `connectionId`, запускает коллекции по номерам и
собирает `report.md` + `report.html` + `junit.xml` + `summary.md`. Чек-лист для ручной приёмки —
[`QA art/Postman_Checklist.md`](../QA%20art/Postman_Checklist.md).


## 10. PostgreSQL доступ с хоста / DBeaver

В `docker-compose.yml` PostgreSQL публикует порт `5433` на хост. Подключение DBeaver: host `localhost`,
port `5433`, database/user/password из `.env`. Автоматический прогон в режиме `--db-mode host` использует
эти же параметры. Для API-тестов публикация порта не обязательна: backend подключается к
`postgres:5432` внутри Docker-сети.

## 11. Остановка и сброс

Остановить контейнеры, сохранив volume БД:

```powershell
docker compose down
```

Полностью удалить контейнеры и данные PostgreSQL (разрушительная операция):

```powershell
docker compose down -v
```

Не выполняйте `down -v`, если не готовы потерять локальную БД и результаты.
