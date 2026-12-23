# Автоматизация Postman-прогона

Документ описывает, как SQL-подготовка набора данных, запуск коллекций и отчёт newman автоматизированы
и как это работает в CI на каждый `push` / `pull_request`.

Дополняет [`01_RUN_SYSTEM.md`](01_RUN_SYSTEM.md) (ручной запуск) и [`02_TEST_DATA_SETUP.md`](02_TEST_DATA_SETUP.md) (ручной SQL).

## 1. Что автоматизировано

| Раньше (вручную) | Теперь |
|---|---|
| Скопировать SQL из `02_TEST_DATA_SETUP.md`, подставить email, выполнить в psql | `postman/sql/00_prepare_dataset.sql` — идемпотентно, параметризовано email и external user |
| Найти `id` подключения и вставить в Postman Environment | Оркестратор сам читает `connectionId` из `bank_connections` и подставляет в рабочее окружение |
| Импортировать 24 коллекции и запускать по одной, следя за порядком | `newman` запускает коллекции по возрастанию числового префикса `00 → 23` |
| Копировать `token`, `goalId`, `budgetId` между коллекциями | Состояние передаётся через `--export-environment` между прогонами |
| Смотреть результаты в консоли | `report.md` + `report.html` + `junit.xml` + `summary.md` + `result.json` |
| Повторный прогон ломался на завершённой цели и созданном бюджете | `--reset` удаляет QA-бюджеты и QA-цели текущего пользователя |
| «Проверить руками на каждом PR» | Workflow `Postman E2E (newman)` на каждый push и pull request |
| «CI можно проверить только на GitHub» | `npm run ci` локально повторяет шаги workflow |

## 2. Состав

```
postman/
├── package.json                     # newman как devDependency, npm-скрипты
├── package-lock.json                # фиксированные версии для CI (npm ci)
├── 03_AUTOMATION.md                 # этот документ
├── sql/
│   ├── 00_prepare_dataset.sql       # идемпотентная подготовка набора данных
│   ├── 03_prepare_scenarios.sql     # изолированные данные для коллекций 17–23
│   ├── 01_verify_dataset.sql        # проверка предусловий (падает при неготовности)
│   └── 02_reset_qa_data.sql         # сброс бюджета месяца и QA-целей
├── scripts/
│   ├── qa-run.mjs                   # оркестратор: ci → dataset → newman → report
│   ├── check-collections.mjs        # статическая проверка скриптов коллекций
│   └── lib/
│       ├── newman-report.mjs        # HTML / Markdown / JUnit отчёты
│       ├── collection-check.mjs     # поиск SyntaxError и зарезервированных имён
│       └── checklist.mjs            # генератор Markdown-артефакта чек-листа
└── collections/                     # 24 коллекции, порядок задаётся префиксом
```

Вне `postman/`:

- `.github/workflows/postman-newman.yml` — CI-пайплайн;
- `QA art/Postman_Checklist.md` — единый Markdown-артефакт: чек-листы API, SQL-набора,
  CI-пайплайна, переменных, журналы прогона и дефектов (генерируется из коллекций).

## 3. Быстрый старт (локально)

Требования: Docker Desktop (Linux engine), Node.js ≥ 20, файл `.env` в корне репозитория.

```powershell
# Вариант «как в CI»: при отсутствии .env скопирует .env.example, поднимет стек и всё прогонит
cd postman
npm install
npm run ci

# Вариант вручную: стек отдельно, прогон отдельно
cd ..
docker compose up -d --build postgres same-bank backend
cd postman
npm run qa -- --reset
```

`npm run ci` — локальная копия шагов workflow: копирование `.env.example` в `.env` с генерацией JWT, `docker compose up --wait`,
SQL-набор, коллекции по номерам, отчёт. Стек после прогона остаётся запущенным (остановить:
`docker compose down`).

Результат — каталог `postman/reports/run-<UTC-время>/`:

| Файл | Назначение |
|---|---|
| `report.html` | Основной отчёт: сводка, коллекции, проверки, тела запросов/ответов упавших шагов |
| `report.md` | Тот же отчёт в Markdown — для PR, чата и ревью |
| `junit.xml` | JUnit для CI и трекинга тестов |
| `summary.md` | Короткая сводка для PR / `$GITHUB_STEP_SUMMARY` |
| `result.json` | Та же модель, что в HTML, для машинной обработки |
| `raw/*.json` | Сырые JSON-экспорты newman (по коллекции) |
| `junit/*.xml` | JUnit-экспорт newman по коллекции |
| `environment.json` | Рабочее окружение прогона (**содержит JWT и пароль — не коммитить и не публиковать**) |
| `manifest.json` | Метаданные прогона: порядок, коды выхода, длительности, commit |

Открыть отчёт: `start postman/reports/run-<...>/report.html`.

### Полезные команды

```powershell
npm run ci                                       # локальная копия CI-пайплайна (скопирует .env.example при отсутствии .env)
npm run ci -- --no-build                         # без пересборки образов (быстрее)
npm run check:collections                        # статическая проверка скриптов коллекций
npm run qa:list                                  # порядок запуска и число запросов
npm run qa -- --reset --fail-fast                # остановиться на первой упавшей коллекции
npm run qa -- --no-dataset --connection-id <uuid> # без SQL: connectionId задан вручную
npm run qa -- --only 00,01,02                    # короткий smoke-прогон
npm run qa -- --skip 15,16                       # исключить коллекции
npm run qa:dataset                               # только SQL-набор
npm run qa:test                                  # только newman (dataset уже готов)
npm run qa:report -- --out reports/run-<...>     # пересобрать отчёт
npm run checklist                                # перегенерировать QA art/Postman_Checklist.md
```

Команды `qa`, `ci` и `qa:test` перед запуском newman автоматически выполняют
`check:collections` и падают с точным списком проблем, если скрипт коллекции сломан.

Запуск без `npm`-обёртки (если PowerShell блокирует `npm.ps1`):

```powershell
node postman/scripts/qa-run.mjs run --reset --push-test --scheduler-test
```

## 4. Набор данных (SQL)

### 4.1. Почему SQL

В ветке `featue/goals` нет API создания категорий и банковского подключения, поэтому предусловия
создаются напрямую в PostgreSQL (см. `02_TEST_DATA_SETUP.md`). Автоматизация просто делает это
идемпотентно и параметризованно.

### 4.2. Что создаёт `00_prepare_dataset.sql`

1. Проверяет, что bootstrap-пользователь (`:qa_email`) существует и `ACTIVE`, иначе падает с подсказкой
   про `APP_BOOTSTRAP_*` и `SPRING_PROFILES_ACTIVE=local`.
2. Создаёт (или реактивирует) две пользовательские категории `EXPENSE`: `QA Groceries`, `QA Transport`.
3. Создаёт/обновляет активное подключение `SAME_BANK` с `external_account_id = external_user_id = ext-user-1`.
4. Контролирует результат: ≥ 2 активные категории, ≥ 1 активное подключение.

Повторный запуск не создаёт дублей: категории проверяются по `lower(name)`, подключение — через
`ON CONFLICT (user_id, provider_code, external_account_id)`.

### 4.3. Параметры

| Параметр psql | Значение по умолчанию | Источник |
|---|---|---|
| `:qa_email` | `admin@example.com` | `login` из Postman Environment / `--login` / `QA_LOGIN` |
| `:external_user_id` | `ext-user-1` | `--external-user-id` / `QA_EXTERNAL_USER_ID` |

### 4.4. Как выполняется

| Режим | Команда | Когда |
|---|---|---|
| `docker` (по умолчанию) | `docker compose -f docker-compose.yml exec -T postgres psql ... -f -` | стек поднят в Docker |
| `host` | `psql` с `PGHOST/PGPORT/PGUSER/PGPASSWORD`, порт 5433 | PostgreSQL опубликован на хост |

```powershell
node postman/scripts/qa-run.mjs dataset --db-mode host --psql "C:\Program Files\PostgreSQL\16\bin\psql.exe"
```

После подготовки SQL оркестратор отдельным запросом получает `connectionId` и записывает его в рабочее
окружение `postman/reports/<run>/environment.json`. Исходный
`FinanceApp_Local.postman_environment.json` не изменяется — `PASTE_UUID_FROM_SQL` остаётся заглушкой.

### 4.5. Сброс (`--reset`)

`02_reset_qa_data.sql` удаляет **только** у указанного QA-пользователя:

- все бюджеты (аллокации — каскадно);
- цели с именем `QA накопительная цель` (взносы — каскадно).

Пользователь, категории, подключение и импортированные транзакции сохраняются: повторная синхронизация
в коллекции 08 проверяет дедупликацию. Без `--reset` второй прогон упадёт на 409 при создании бюджета
текущего месяца и на завершённой цели из коллекции 07.

## 5. Порядок запуска и передача состояния

Коллекции выполняются по возрастанию числа в имени файла: `00_…` → `23_…`. Внутри коллекции newman
идёт по порядку запросов. После каждой коллекции newman экспортирует изменённое окружение
(`--export-environment`), и следующая коллекция читает уже обновлённые `token`, `goalId`, `transactionId`
и т. д.

| № | Коллекция | Что нужно до запуска | Что записывает |
|---:|---|---|---|
| 00 | Health check | стек healthy | — |
| 01 | POST /v1/auth/login | bootstrap-пользователь | `token` |
| 02 | GET /v1/auth/me | `token` | `authenticatedUserId` |
| 03 | GET /v1/categories | `token`, категории из SQL | `firstCategoryId`, `secondCategoryId`, `categoryId` |
| 04 | POST /v1/goals | `token` | `goalId` |
| 05 | GET /v1/goals | `token` | — |
| 06 | GET /v1/goals/{goalId} | `goalId` | — |
| 07 | POST /v1/goals/{goalId}/contributions | `goalId`; **завершает цель** | `contributionId` |
| 08 | Sync bank connection | `token`, SQL `connectionId` | `month`, `syncRunId` |
| 09 | GET /v1/transactions | транзакции после 08 | `transactionId`, `transactionVersion` |
| 10 | GET /v1/transactions/{id} | `transactionId` | `transactionVersion` |
| 11 | PUT .../category | две категории, `transactionVersion` | `categoryId`, `transactionVersion` |
| 12 | POST /v1/budgets | две категории; бюджет месяца не создан | `budgetId`, `budgetVersion` |
| 13 | GET /v1/budgets/{id} | `budgetId` | `budgetVersion` |
| 14 | PUT /v1/budgets/{id} | `budgetId`, `budgetVersion` | `budgetVersion` |
| 15 | Same Bank: список | Same Bank доступен, `ext-user-1` | `sameBankCursor` |
| 16 | Same Bank: upsert | Same Bank доступен | `month`, `bankOperationAt` |

Если коллекция не имеет числового префикса, она пропускается с предупреждением; дубли номеров и разрывы
нумерации тоже выводятся предупреждением.

> В `01_RUN_SYSTEM.md` §9 раньше использовалась устаревшая нумерация (`10 — GET /v1/categories`,
> `14 — POST /v1/sync`). Актуальный порядок — таблица выше и `npm run qa:list`.

## 6. Отчёт newman

`report.html` — self-contained файл без внешних CDN, открывается локально и из артефакта CI:

- шапка: общий статус, окружение, `baseUrl`, Same Bank, ветка/commit, `connectionId`, ссылка на CI-запуск;
- плитки: коллекции, запросы, упавшие запросы, проверки, упавшие проверки, pass rate, длительность;
- секция на коллекцию: статус, счётчики, время, таблица запросов;
- в строке: метод, endpoint, фактический код, время, чипы проверок `✓/✗`;
- у упавших — детали: текст ошибки, тело запроса/ответа (до 4000 символов);
- поиск по запросам/endpoint'ам/проверкам и фильтр «только упавшие».

`report.md` — тот же отчёт в Markdown: сводка, таблица коллекций, детальные таблицы запросов,
упавшие проверки и тела упавших шагов в `<details>`. Удобно приложить к PR, задаче или в чат.

`junit.xml` — агрегированный: `testsuite` на коллекцию, `testcase` на запрос, `failure` на каждую упавшую
проверку, `error` на ошибку запроса/скрипта, `skipped` на пропущенную фильтром коллекцию.

Коды выхода оркестратора:

| Код | Значение |
|---:|---|
| 0 | все проверки прошли |
| 1 | есть упавшие проверки/коллекции (см. отчёт) |
| 2 | ошибка конфигурации или подготовки (SQL, connectionId, newman, каталоги) |

## 7. CI: push и pull request

Workflow: `.github/workflows/postman-newman.yml`, job `Newman E2E + SQL dataset`.

Триггеры: `push` (любая ветка), `pull_request`, ручной `workflow_dispatch`.

Шаги:

1. checkout, Node.js 22, `npm ci` в `postman/`;
2. `npm run check:collections` — статическая проверка скриптов: синтаксис и запрет
   зарезервированных имён песочницы (например, `const data`);
3. `.env` создаётся копированием `.env.example`, генерируется только `JWT_SECRET_BASE64`
   (`openssl rand -base64 32`); остальные параметры (БД, bootstrap-пользователь,
   `SAME_BANK_SERVICE_TOKEN`, `SPRING_PROFILES_ACTIVE=local`) — из `.env.example`;
4. `docker compose up -d --build --wait --wait-timeout 420 postgres same-bank same-notification backend`;
5. проверка `flyway_schema_history`;
6. `node scripts/qa-run.mjs run --reset --push-test --scheduler-test --out reports/ci` —
   SQL-набор, все коллекции 00 → 23 и общий отчёт; qa-run сам пересоздаёт same-notification
   перед набором данных для push-тестов и на время коллекции 23 переключает backend на
   `SYNC_CRON=*/10 * * * * *`, возвращая исходный cron после прогона;
7. при падении — `docker compose logs` в артефакт;
8. всегда: `summary.md` в GitHub Step Summary, артефакт `postman-newman-report`
   (14 дней), `docker compose down -v`.

`login`, `password` и `sameBankToken` для Postman берутся из `.env`
(`APP_BOOTSTRAP_USER_EMAIL`, `APP_BOOTSTRAP_USER_PASSWORD`, `SAME_BANK_SERVICE_TOKEN`) —
отдельные `QA_*`-переменные и захардкоженные креды не используются.

Где смотреть результат:

- **Summary запуска** — таблица по коллекциям и список упавших проверок;
- **Artifacts → postman-newman-report** — `report.md` (Markdown), `report.html` (открыть в браузере), `junit.xml`, `raw/`, логи;
- **Job log** — консольный вывод newman по каждому запросу.

Секреты и данные: `.env` и `environment.json` в артефакты не попадают (там JWT и пароль QA-пользователя).

### 7.1. Запуск CI локально

Три способа — от самого близкого к рабочему процессу до полного эмулятора GitHub Actions.

**1. `npm run ci` — локальная копия пайплайна (рекомендуется).**

```powershell
cd postman
npm install          # один раз
npm run ci           # .env → docker compose up --wait → SQL → newman → отчёт
```

Что делает команда:

1. если `.env` нет — копирует `.env.example` в `.env` и заменяет в копии только
   `JWT_SECRET_BASE64` на сгенерированный (32 случайных байта, Base64). Остальные значения
   (БД, bootstrap-пользователь, `SAME_BANK_SERVICE_TOKEN`, профиль `local`) берутся из
   `.env.example` как есть;
2. если `.env` уже есть — не меняет его, но проверяет обязательные параметры (JWT ≥ 32 байта после
   Base64, `SPRING_PROFILES_ACTIVE=local`, пароль 12…72 байта) и падает с точным списком проблем;
3. поднимает PostgreSQL и проверяет пароль: если volume БД создан раньше с другим
   `POSTGRES_PASSWORD`, пароль роли синхронизируется с `.env` (источник истины — `.env`), после чего
   поднимаются `same-bank`, `same-notification` и `backend`;
4. делает `run --reset`: SQL-набор, 24 коллекции по порядку, отчёты;
5. печатает пути к `report.md` / `report.html` / `junit.xml`.

Полезно: `npm run ci -- --no-build` (без пересборки образов), `npm run ci -- --only 00,01,02`
(короткий прогон), `npm run ci -- --reinit-db` (пересоздать volume БД, если пароль/схема
несовместимы — локальные данные будут потеряны). Стек остаётся запущенным — остановить:
`docker compose down`.

**2. Вручную, шаг за шагом.** Ровно те же действия, что в workflow:

| Шаг workflow | Локальная команда |
|---|---|
| Подготовка `.env` | `npm run ci` (скопирует `.env.example` и сгенерирует JWT), либо `Copy-Item .env.example .env` и замена `JWT_SECRET_BASE64` на `openssl rand -base64 32` |
| Сборка и запуск стека | `docker compose up -d --build --wait --wait-timeout 420 postgres same-bank same-notification backend` |
| Проверка Flyway | `docker compose exec -T postgres psql -U smart_budget -d smart_budget -c "SELECT installed_rank, version, success FROM flyway_schema_history ORDER BY installed_rank;"` |
| SQL-набор + коллекции + отчёт | `cd postman && npm run qa -- --reset` |
| Сводка и артефакты | `postman/reports/<run>/summary.md`, `report.md`, `junit.xml` |

**3. `act` — GitHub Actions в Docker (проверка самого workflow).**

```powershell
winget install --id nektos.act -e
act -l                       # список job'ов и шагов, заодно проверка синтаксиса YAML
act push -j newman -P ubuntu-latest=catthehacker/ubuntu:act-latest
```

Ограничения, из-за которых `act` для этого workflow — вспомогательный, а не основной способ:

- для шагов `docker compose` внутри контейнера-раннера нужен Docker CLI/Compose в образе и проброс
  сокета: `--container-options "--privileged -v /var/run/docker.sock:/var/run/docker.sock"`
  (в Docker Desktop на Windows путь сокета другой — обычно `//var/run/docker.sock`);
- сборка образов «внутри act» идёт медленнее и чаще ломается, чем локальный `docker compose`;
- секреты не нужны: workflow не использует `secrets`, но `GITHUB_*`-переменные act подставляет свои.

Для быстрой проверки синтаксиса workflow достаточно `act -l` или `act -n push -j newman`
(dry-run без запуска контейнеров).

## 8. Диагностика

| Симптом | Причина | Что делать |
|---|---|---|
| `connectionId не задан` | не выполнен dataset и нет `--connection-id` | `npm run qa`, либо `--connection-id <uuid>` |
| `password authentication failed for user …` (SQL State 28P01) | volume PostgreSQL создан с прежним паролем, а `.env` изменён | `npm run ci` синхронизирует пароль роли с `.env`; вручную: `docker compose exec -T postgres psql -U <user> -d <db> -c "ALTER USER <user> WITH PASSWORD '<pass>';"`; либо `npm run ci -- --reinit-db` (удалит volume) |
| `Identifier 'data' has already been declared` / `… has already been declared` | скрипт объявляет переменную с именем глобальной переменной песочницы Postman (`data`, `request`, `response`, `tests` и т. п.) | переименовать переменную; проверить: `cd postman && npm run check:collections` |
| `Пользователь … не найден или не ACTIVE` | backend не создал bootstrap-пользователя | проверить `APP_BOOTSTRAP_ENABLED=true`, `APP_BOOTSTRAP_USER_EMAIL/PASSWORD`, `SPRING_PROFILES_ACTIVE=local`; перезапустить backend |
| `01 — POST /v1/auth/login` → 401 | пароль в Postman Environment не совпадает с `.env` | обновить `password`/`--password` |
| 409 при `POST /v1/budgets` | бюджет текущего месяца уже создан прошлым прогоном | `--reset` (`02_reset_qa_data.sql`) |
| 409 при `POST /v1/goals/{id}/contributions` | цель уже завершена коллекцией 07 | повторно выполнить 04 (новый `goalId`) или `--reset` |
| 00 — Health check падает | стек не поднялся | `docker compose ps`, `docker compose logs backend` |
| `Некорректный month` / пустые транзакции | прогон в конце месяца по UTC и по локальному времени | коллекции и Same Bank используют UTC-месяц; запускать SQL/прогон в одну дату |
| `newman не найден` | не выполнен `npm install` | `cd postman; npm install` или `--newman <path>` |
| `docker: permission denied` | Docker Desktop не запущен / нет прав | запустить Docker Desktop, проверить `docker info` |
| `npm.ps1 cannot be loaded` (Windows) | Execution Policy | `node "$env:ProgramFiles\nodejs\node_modules\npm\bin\npm-cli.js" ...` или `Set-ExecutionPolicy -Scope Process Bypass` |
| Пустые `durationMs`/URL в отчёте | отчёт собран из старого формата | пересобрать: `npm run qa:report -- --out <каталог>` |

## 9. Как расширять

**Новая коллекция.** Положить файл `postman/collections/NN_<name>.postman_collection.json`, где `NN` —
следующий свободный номер. Порядок запуска определяется номером, разрывы выводятся предупреждением.
Если коллекция использует новую переменную, добавить её в `FinanceApp_Local.postman_environment.json`.

**Новая SQL-подготовка.** Добавить запрос в `00_prepare_dataset.sql` (идемпотентно) и проверку в
`01_verify_dataset.sql`; при необходимости — в `02_reset_qa_data.sql`. Оркестратор подхватит файлы по имени.

**Новый отчёт.** `scripts/lib/newman-report.mjs` — единственное место, где собираются
HTML-отчёт, `report.md`, `summary.md` и JUnit.

**Чек-лист.** После изменения коллекций:

```powershell
cd postman
npm run checklist                                  # шаблон без статусов
npm run checklist -- --results reports/run-<...>   # заполнить статусы из прогона
```

С `--results` чек-лист получает шапку с итогом прогона, отметки `[x]`/`[ ]` в разделе 5,
фактические коды и статусы в журнале (раздел 8), а комментарии — по упавшим проверкам.
Артефакт собирается из коллекций и `result.json`, поэтому всегда соответствует фактическим шагам.

## 10. Ограничения

- Прогон последовательный: сценарий 409 при параллельных синхронизациях намеренно не включён.
- Нужен Docker (или готовый стек и `--no-dataset --connection-id`).
- Коллекция 08 импортирует 120 demo-операций Same Bank; время прогона зависит от машины.
- `environment.json` рабочего прогона содержит секреты — не публикуйте его.
- SQL-сброс удаляет бюджеты и QA-цели указанного пользователя; не запускайте на данных, которые нужны.
