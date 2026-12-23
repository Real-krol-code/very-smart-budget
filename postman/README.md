# Postman/Newman — системное API-тестирование very-smart-budget

Актуально на 21.12.2026, ветка `develop`. Коллекции построены по **фактическим контроллерам/DTO** и основному контракту [api-contract/openapi.yaml](../api-contract/openapi.yaml). Каталог `docs/api` (кроме contracts.md) по указанию пользователя не изменялся и вне зоны текущей работы; его OpenAPI-копии могут быть устаревшими.

## 1. Состав

```text
postman/
├── collections/                         # 25 коллекций 00…24, порядок по числовому префиксу
├── FinanceApp_Local.postman_environment.json
├── scripts/
│   ├── qa-run.mjs                       # dataset + newman + отчёты + управление Compose
│   ├── check-collections.mjs            # статическая проверка структуры/скриптов
│   ├── check-environment.mjs            # проверка обязательных ключей/URL environment
│   └── lib/                             # checklist/report/collection-check
├── sql/
│   ├── 00_prepare_dataset.sql           # QA-пользователь, категории, bank connection
│   ├── 01_verify_dataset.sql            # проверка предусловий
│   ├── 02_reset_qa_data.sql             # сброс бюджетов/QA-целей
│   └── 03_prepare_scenarios.sql         # изолированные месяцы 2030-01…07, правила, фикстуры
├── mocks/same-notification-mock.mjs    # опциональная QA-заглушка push
├── reports/                             # артефакты прогонов (raw/JUnit/HTML/Markdown/result)
├── 01_RUN_SYSTEM.md                     # запуск стека/окружения
├── 02_TEST_DATA_SETUP.md                # описание тестовых данных
└── 03_AUTOMATION.md                     # устройство автоматизации
```

Требования: Node.js ≥20, `newman` 6.2.3 (`npm ci` в `postman/`), Docker Desktop/Engine + Compose, запущенный стек `postgres`, `same-bank`, `same-notification`, `backend` с bootstrap-пользователем из `.env` (`APP_BOOTSTRAP_ENABLED=true`, `SPRING_PROFILES_ACTIVE=local`). Подробнее — [01_RUN_SYSTEM.md](01_RUN_SYSTEM.md).

## 2. Окружение

`FinanceApp_Local.postman_environment.json` содержит (значения задаются `.env`, qa-run или вручную):

- `baseUrl` (`http://localhost:8080`), `sameBankBaseUrl` (`http://localhost:8081`), `sameNotificationBaseUrl` (`http://localhost:8082`);
- `login`, `loginUpper`, `password`, `token`, `authenticatedUserId`; `otherUserLogin`, `otherUserToken` — для изоляции доступа;
- `sameBankClientId` (`finance-backend`) — **обязателен для новых маршрутов Same Bank** `/v1/clients/{clientId}/...` и `/test/clients/{clientId}/...`; qa-run берёт `SAME_BANK_CLIENT_ID`/`QA_SAME_BANK_CLIENT_ID` либо default;
- `sameBankToken` (`X-Service-Token`), `sameNotificationToken` (Bearer для Same Notification), `externalUserId=ext-user-1`, `connectionId`, `invalidConnectionId`;
- `rateLimitClientIp` — фиксированный IP для негативного сценария 429; заголовок `X-Forwarded-For` от прямых клиентов backend больше не доверяет, лимит входа считается по IP+нормализованному логину, а регистрации — по IP;
- тестовые месяцы `qaMonth=2030-01`, `notificationMonth=2030-02`, `limitMonth=2030-03`, `classificationMonth=2030-04`, `historyMonth=2030-05`, `emptyMonth=2019-01` (создаются `03_prepare_scenarios.sql`);
- `month`, `goalId`, `contributionId`, `budgetId`, `budgetVersion`, `transactionId`, `transactionVersion`, `firstCategoryId`, `secondCategoryId`, `categoryId`, `notificationFixture*Id`, `pushFixtureNotificationId`, `sameBankCursor`, `syncRunId` и др. — состояние между коллекциями; qa-run экспортирует environment после каждой коллекции;
- `pushTestEnabled`, `schedulerTestEnabled` — включаются флагами `--push-test`/`--scheduler-test`.

Проверка: `npm run check:environment` (ключи, дубли, URL, IPv4) и `npm run check:collections` (25 коллекций, синтаксис скриптов, зарезервированные имена).

## 3. Запуск

```powershell
cd postman
npm ci
npm run check:collections
npm run check:environment

# полный regression/E2E: reset + все 25 коллекций + push + scheduler
node scripts/qa-run.mjs run --reset --push-test --scheduler-test --out reports/final

# smoke: только критический путь
npm run qa:smoke
# regression alias полного прогона
npm run qa:regression
```

`qa-run run/ci`:
1. применяет SQL-набор (`02_reset_qa_data.sql` при `--reset`, `00_prepare_dataset.sql`, `03_prepare_scenarios.sql`, `01_verify_dataset.sql`);
2. для `run`/`ci` **пересоздаёт контейнер `same-bank`** (in-memory демо/QA-операции не должны зависеть от прошлого прогона) и сбрасывает `same-notification` при `--push-test`; для коллекции 23 переключает backend на `SYNC_CRON=*/10 * * * * *`, после прогона возвращает исходный cron;
3. запускает Newman строго `00 → 24`, экспортирует environment и сохраняет raw JSON/JUnit;
4. формирует `result.json`, `manifest.json`, `summary.md`, `report.md`, `report.html`, `junit.xml`.

Полезные флаги: `--only 01,23`, `--skip 22`, `--fail-fast`, `--out <dir>`, `--no-dataset`, `--scheduler-test`, `--push-test`, `--reuse-*`; полный список — `node scripts/qa-run.mjs --help`.

## 4. Коллекции и актуальные проверки

Всего **25 коллекций, 246 запросов, 474 проверки** (`pm.test`). Коллекция `24 — POST /v1/auth/register` добавлена на ветке `feature/registration-test`: успешная регистрация и нормализация email, дубликаты, валидация и защита от назначения роли, вход и защищённые ресурсы с полученным JWT, отсутствие пароля в ответе, rate limiting регистрации. Полный прогон на `develop` ранее: **0 упавших запросов/проверок** (`reports/final`); актуальный результат ветки фиксируется в отдельном отчёте прогона.

| № | Коллекция | Запросов | Ключевые проверки |
|---:|---|---:|---|
| 00 | health Backend + Same Bank | 2 | health UP |
| 01 | auth login | 10 | успех/неверный пароль/пустой login/верхний регистр; JWT contract, no-store; 5×401 и 6-я 429 `RATE_LIMITED` + `Retry-After` на отдельном IP |
| 02 | auth/me | 4 | JWT, 401 без/поддельный/Basic |
| 03 | categories | 4 | 200 массив, 401, Bearer-регистр |
| 04 | goals create | 7 | `{name,targetMinor,deadline}`, обязательный `Idempotency-Key`, 400 схема, 422 `DEADLINE_IN_PAST`, replay 201 тот же id, иной body 409 |
| 05 | goals list | 8 | список — массив GoalView; создание A/B/C, наличие всех, пополнение до `ACHIEVED`, статусы, 401; без устаревших status/limit/cursor |
| 06 | goals get | 4 | GoalView, 404/400/401 |
| 07 | goals contributions | 16 | `{amountMinor}`, ContributionResult, replay 201, 422 сверх остатка/`GOAL_NOT_ACTIVE`, 409 конфликт тела, 400 нулевая/отрицательная; последовательные взносы 100→300→600 bp 1000→3000→6000; чужая цель 404 |
| 08 | sync manual | 13 | ручной sync, 400/404, повтор COMPLETE, 500→FAILED без inserts, восстановление, PARTIAL 3+4, отсутствие дублей; поля `received/added/skipped/rejected/unprocessed/changedDuplicates/classificationFailed` |
| 09 | transactions list | 6 | Operation DTO (`amountMinor`,`direction`,`category`,`version`), next page cursor без дублей, limit=100 граница, 101/0 →400, битый cursor→400 |
| 10 | transactions get | 4 | Operation DTO, 404, 400 UUID, 401 |
| 11 | assign category | 11 | version conflict, CATEGORY_UNAVAILABLE 422, no-op, пересчёт, история |
| 12 | budgets create | 4 | 201, Idempotency-Key, конфликт ключа/валидация |
| 13 | budgets get | 4 | 200, 404, 401 |
| 14 | budgets update | 4 | версия, доли, запрет прошлого месяца |
| 15 | Same Bank list | 4 | реальный `/v1/clients/{clientId}/users/{externalUserId}/transactions`, 10+nextCursor, следующая страница без дублей, 400 month, 401 без service token |
| 16 | Same Bank upsert | 4 | реальный `/test/clients/{clientId}/...`, создание/повтор/изменение id, проверка через GET того же клиента, 401 |
| 17 | dashboard | 14 | структура, total=категории+без категории, topExpenses Operation, исключение income/PENDING, сумма 158506 minor, перекатегоризация +10000/−10000, нулевой лимит→usedBasisPoints null, пустой месяц, 400/401 |
| 18 | notifications | 9 | page/detail, точные снимки фикстур, изоляция, 404/401/400 |
| 19 | budget limit notifications | 30 | 79.6% нет, 80.2% LIMIT_80, 100.2% LIMIT_100, 110.2% без дубля, переносы категорий, повторные пересечения, снимок `spentMinor/limitMinor/objectUrl` |
| 20 | auto classification | 17 | MERCHANT_EQUALS/MCC_EQUALS/DESCRIPTION_CONTAINS/NO_MATCH/CATEGORY_UNAVAILABLE, невалидные 2 отклонены, changed duplicate не перезаписывает ручную категорию/сумму |
| 21 | category history | 21 | summary/detail, previous/new snapshots, initiator, objectUrl, порядок, пустая история, чужая 404, 401/400 |
| 22 | Same Notification push | 13 | health, 202/400/401/503+Retry-After, идемпотентность, `/test/delivered`, реальная доставка PushWorker, отсутствие дублей |
| 23 | scheduler | 21 | автоматический импорт новых операций через реальный `SYNC_CRON`, идемпотентность тика, HTTP 500 → не импортировано, восстановление, поля Operation, QA faults 400/401/200 |

### Что изменилось в API и как обновлены коллекции

- **Goals:** старые `targetAmount/currency/targetDate/description` заменены на `name/targetMinor/deadline`; ответ — `GoalView` с `savedMinor/remainingMinor/progressBasisPoints/deadline/remainingMonths/recommendedMonthlyMinor/status`; пополнения — `{amountMinor}` и ответ `{contributionId,amountMinor,createdAt,goal}`; статус завершённой — `ACHIEVED`; повтор ключа — 201; неактивная — 422 `GOAL_NOT_ACTIVE`. Список — массив без фильтра/курсора.
- **Transactions:** старый `TransactionView` (`amount/type/status/merchantName/classificationMethod/categoryId`) заменён на `Operation` (`amountMinor/direction/description/category{id,name}|null/version`, optional `merchant/mcc`). `limit` — 1..100; `$.limit` в ответе отсутствует; фильтры `type/categoryId` удалены из публичного API, поэтому устаревшие запросы заменены на проверки курсора/границ limit/`direction`.
- **Sync:** `SUCCESS/PARTIAL_SUCCESS/FAILED` → `COMPLETE/PARTIAL/FAILED`; `fetched/inserted/updated/unchanged/invalid/failed` → `received/added/skipped/rejected/unprocessed/changedDuplicates/classificationFailed`.
- **Same Bank:** добавлен обязательный `clientId` в путь; `sameBankClientId=finance-backend`; изменённые ответы и QA-инъекции; при повторных прогонах state сбрасывается пересозданием контейнера.
- **Проверки не ослаблены:** точные HTTP-коды, точные суммы/поля/причины ошибок и негативные сценарии сохранены; устаревшие проверки заменены эквивалентными актуальными, а не удалены.

## 5. Отчёты и CI

`node scripts/qa-run.mjs run ...` пишет в `--out`:
- `result.json`, `manifest.json`, `environment.json` (содержит JWT/пароль — не публиковать), `summary.md`, `report.md`, `report.html`, `junit.xml`;
- `raw/<NN>_*.json` и `junit/<NN>_*.xml` по коллекциям;
- отчёт содержит таблицу коллекций, упавшие проверки/тела запросов и ответы.

Workflow `.github/workflows/postman-newman.yml`: Node 22, `npm ci`, `check:collections`, `check:environment`, создание `.env`, `docker compose config --quiet`, `docker compose build/up --wait`, `ps`, проверка `flyway_schema_history`, полный `qa-run.mjs run --reset --push-test --scheduler-test --out reports/ci`, сбор `docker-compose.log` при падении, summary, публикация HTML/Markdown/JUnit/JSON/raw, always `docker compose down -v --remove-orphans`.

Локальный чек-лист коллекций генерируется `node scripts/qa-run.mjs checklist --results reports/final` в [QA art/Postman_Checklist.md](../QA art/Postman_Checklist.md); актуальные результаты — в `reports/final/summary.md`/`report.html`. Подробности данных — [02_TEST_DATA_SETUP.md](02_TEST_DATA_SETUP.md), устройство автоматизации — [03_AUTOMATION.md](03_AUTOMATION.md).
