# RUNBOOK нагрузочных профилей Gatling

## 1. Профили и бюджеты времени

| Профиль | Алиас | VU (closed model) | Ramp | Plateau | Всего | Think time |
|---|---|---:|---:|---:|---:|---:|
| `load1000` | `1000` | 1000 | 30 с | 150 с | **180 с (3 мин)** | 100 мс |
| `load5000` | `5000` | 5000 | 60 с | 300 с | **360 с (6 мин)** | 100 мс |
| `load10000` | `10000` | 10000 | 120 с | 480 с | **600 с (10 мин)** | 100 мс |

Число в имени — одновременно работающие виртуальные пользователи, а не RPS.
Итоговая длительность = `PERF_RAMP_SECONDS + PERF_HOLD_SECONDS`. Значения лежат
в `src/gatling/resources/performance-profiles.properties`; окружение может их
переопределить, но тогда бюджет длительности тоже меняется.

Это read-only профили для `FullUserJourneySimulation`, `DashboardSimulation`,
`TransactionSimulation`, `AuthSimulation`, `CategorySimulation`,
`NotificationSimulation`. Все три высоких профиля помечены как тяжёлые:
нужен `PERF_CONFIRM_NON_PROD=true` и выделенный не-production стенд.
`smoke`, `load25`/`normal`, `load100`/`stress`, `soak` сохранены как меньшие
диагностические/длительные режимы.

Write-симуляции (`BudgetSimulation`, `GoalSimulation`) однопроходные: каждый VU
создаёт свой набор данных и завершается; plateau для них не применяется.
Для `PERF_USERS>1` нужен CSV-пул отдельных аккаунтов и `PERF_ALLOW_WRITES=true`.
Не используйте write-профили на 1000–10000 без отдельной подготовленной БД:
это создаст соответственно 1000–10000 аккаунтов/наборов данных.

**Не запускайте `load1000`/`load5000`/`load10000` на production.** На одном
ноутбуке backend, PostgreSQL, Docker и Gatling конкурируют за CPU/RAM/сеть.
Такие результаты не являются capacity-оценкой backend. Для 5000–10000 VU
используйте отдельный, желательно распределённый load generator и увеличьте
`PERF_GATLING_HEAP` (стартово `4G–8G`); при OOM/GC-паузах добавьте генераторы.

## 2. Подготовка окружения

Требования: JDK 25, Docker Desktop/Engine с Compose, Node не требуется для
Gatling, свободные порты 18080/55432 по умолчанию.

```powershell
# PowerShell из корня репозитория
powershell -NoProfile -ExecutionPolicy Bypass -File .\performance-tests\scripts\init-performance-env.ps1
docker compose --env-file performance-tests/performance.env -f docker-compose.performance.yml up -d --build --wait --wait-timeout 420
Invoke-RestMethod http://127.0.0.1:18080/actuator/health
```

Linux/macOS:

```bash
bash performance-tests/scripts/init-performance-env.sh
docker compose --env-file performance-tests/performance.env -f docker-compose.performance.yml up -d --build --wait --wait-timeout 420
curl -fsS http://127.0.0.1:18080/actuator/health
```

`performance-tests/performance.env` не коммитится. Не перегенерируйте пароль,
пока существует volume performance-БД: PostgreSQL применяет его только при
первой инициализации. Пересоздание только этого изолированного volume:
`docker compose --env-file performance-tests/performance.env -f docker-compose.performance.yml down -v`
(не затрагивает dev-volume). Затем снова `up`.

Загрузите read-fixtures (идемпотентный SQL):

```powershell
$env:PERF_READ_EMAIL = "perf-read@example.test"
$env:PERF_MONTH = (Get-Date).ToUniversalTime().ToString("yyyy-MM")
docker compose --env-file performance-tests/performance.env -f docker-compose.performance.yml cp performance-tests/sql/seed-read-fixtures.sql postgres:/tmp/seed-read-fixtures.sql
docker compose --env-file performance-tests/performance.env -f docker-compose.performance.yml exec -T -e PERF_EMAIL=$env:PERF_READ_EMAIL -e PERF_MONTH=$env:PERF_MONTH postgres sh -c 'psql -U "$POSTGRES_USER" -d "$POSTGRES_DB" -v ON_ERROR_STOP=1 -v perf_email="$PERF_EMAIL" -v perf_month="$PERF_MONTH" -f /tmp/seed-read-fixtures.sql'
```

## 3. Переменные для запуска

```powershell
# После init-performance-env.ps1 значения уже в performance.env; загрузим их.
Remove-Item Env:PERF_USERS_FILE -ErrorAction SilentlyContinue
Remove-Item Env:PERF_USERS, Env:PERF_RAMP_SECONDS, Env:PERF_HOLD_SECONDS, Env:PERF_THINK_TIME_MS, Env:PERF_MAX_FAILED_PERCENT -ErrorAction SilentlyContinue
$perfEnv = @{}
Get-Content performance-tests\performance.env | Where-Object { $_ -and $_ -notmatch '^\s*#' } | ForEach-Object {
  $key, $value = $_ -split '=', 2
  $perfEnv[$key] = $value
}
$env:PERF_BASE_URL = "http://127.0.0.1:$($perfEnv['PERF_BACKEND_PORT'])"
$env:PERF_TARGET_ENV = "local"
$env:PERF_LOGIN = $perfEnv['PERF_BOOTSTRAP_EMAIL']
$env:PERF_PASSWORD = $perfEnv['PERF_BOOTSTRAP_PASSWORD']
$env:PERF_MONTH = (Get-Date).ToUniversalTime().ToString("yyyy-MM")
$env:PERF_CURRENT_MONTH = $env:PERF_MONTH
```

Linux/macOS:

```bash
set -a
. performance-tests/performance.env
set +a
unset PERF_USERS_FILE PERF_USERS PERF_RAMP_SECONDS PERF_HOLD_SECONDS PERF_THINK_TIME_MS PERF_MAX_FAILED_PERCENT
export PERF_BASE_URL="http://127.0.0.1:${PERF_BACKEND_PORT:-18080}"
export PERF_TARGET_ENV=local
export PERF_LOGIN="$PERF_BOOTSTRAP_EMAIL"
export PERF_PASSWORD="$PERF_BOOTSTRAP_PASSWORD"
export PERF_MONTH="$(date -u +%Y-%m)"
export PERF_CURRENT_MONTH="$PERF_MONTH"
```

Не смешивайте `PERF_USERS_FILE` с `PERF_LOGIN`/`PERF_PASSWORD`. Не задавайте
`PERF_USERS`, если нужен ровно размер VU из профиля. Секреты не выводятся в
отчёт и логи; JWT остаётся только в памяти сессии.

Приложение не доверяет `X-Forwarded-For` от прямых клиентов: пороги rate limiter
явно повышены в изолированном `docker-compose.performance.yml` только для
нагрузочного стенда. На каждый VU выполняется один вход; JWT переиспользуется
для остальных запросов сессии.

## 4. Запуск профилей

PowerShell (после раздела 3):

```powershell
# 1000 пользователей, 30 с ramp + 150 с plateau = 3 минуты
$env:PERF_PROFILE = "load1000"
$env:PERF_CONFIRM_NON_PROD = "true"
$env:PERF_GATLING_HEAP = "4G"
.\gradlew.bat :performance-tests:gatlingRun --simulation=org.example.performance.FullUserJourneySimulation --console=plain

# 5000 пользователей, 60 + 300 = 360 с = 6 минут
$env:PERF_PROFILE = "load5000"
$env:PERF_CONFIRM_NON_PROD = "true"
$env:PERF_GATLING_HEAP = "8G"
.\gradlew.bat :performance-tests:gatlingRun --simulation=org.example.performance.FullUserJourneySimulation --console=plain

# 10000 пользователей, 120 + 480 = 600 с = 10 минут
$env:PERF_PROFILE = "load10000"
$env:PERF_CONFIRM_NON_PROD = "true"
$env:PERF_GATLING_HEAP = "8G"
.\gradlew.bat :performance-tests:gatlingRun --simulation=org.example.performance.DashboardSimulation --console=plain
```

Linux/macOS — те же переменные через `export`:

```bash
export PERF_PROFILE=load1000
export PERF_CONFIRM_NON_PROD=true
export PERF_GATLING_HEAP=4G
./gradlew :performance-tests:gatlingRun --simulation=org.example.performance.FullUserJourneySimulation --console=plain
```

Перед полным прогоном проверьте короткий `smoke` (1 VU, 2+8 с) на том же
стенде. Сначала запускайте `load1000`, затем `load5000`, затем `load10000`,
наблюдая CPU/RAM/соединения backend и PostgreSQL, ошибки/timeout и HikariCP.
Не запускайте несколько тяжёлых профилей одновременно на одном стенде.
Сначала завершите/остановите предыдущий прогон и при необходимости пересоздайте
read-fixtures. `load25`/`load100` остаются удобными ступенями диагностики.

## 5. Отчёты, ошибки, завершение

Gatling сохраняет HTML в `performance-tests/build/reports/gatling/`. CI
workflow `performance-smoke.yml` запускает только `smoke` и публикует отчёт.
Тяжёлые профили в обычный CI не входят и запускаются вручную на выделенном
стенде; фактические результаты `load1000`/`load5000`/`load10000` нужно
приложить к QA-отчёту после реального прогона.

Контроль корректности — `PERF_MAX_FAILED_PERCENT` (не latency-SLO). Для
высоких исследовательских профилей по умолчанию 100: прогон не падает
автоматически по ошибкам, но отчёт показывает KO/5xx/timeout. Для приёмочного
прогона задайте явный допустимый процент, например `PERF_MAX_FAILED_PERCENT=0`.
В проекте нет утверждённых p95/p99 SLO; не выдумывайте пороги без baseline.

После работы остановите только performance-стек:

```powershell
docker compose --env-file performance-tests/performance.env -f docker-compose.performance.yml down -v --remove-orphans
```

## 6. Типовые ошибки

| Сообщение | Действие |
|---|---|
| `PERF_CONFIRM_NON_PROD=true` required | Подтвердите выделенный не-production стенд; не запускайте на production. |
| `Configure either PERF_USERS_FILE or PERF_LOGIN/PERF_PASSWORD` | Очистите неиспользуемую переменную в текущей оболочке. |
| `password authentication failed for user "perf_user"` | Volume создан со старым паролем; пересоздайте только performance-volume (`down -v`, затем `up`). |
| `OutOfMemoryError`/долгие GC-паузы генератора | Увеличьте `PERF_GATLING_HEAP` и/или используйте несколько генераторов. |
| Массовые 429 на входе | Проверьте, что стек запущен с `docker-compose.performance.yml` (там явно подняты `APP_RATE_LIMIT_*`); не отключайте rate limiter в production-конфигурации. |
| `PERF_TRANSACTION_LIMIT must be...` | Фактический максимум API — 100; используйте 1..100. |
