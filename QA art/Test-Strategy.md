# Стратегия тестирования very-smart-budget

> **Актуализировано:** 21.12.2026, ветка `develop` (рабочее дерево после QA-актуализации).
> **Объект:** три исполняемых Java-модуля — `backend`, `same-bank`, `same-notification` — и отдельный нагрузочный модуль `performance-tests`.

## 1. Источники истины

| Область | Источник | Примечание |
|---|---|---|
| Client API | [api-contract/openapi.yaml](../api-contract/openapi.yaml) | Основная спецификация. `docs/api` **вне зоны текущей работы и не изменялась по указанию пользователя**; находящиеся там старые копии могут расходиться с кодом |
| Внутренние правила и повторы | [docs/api/contracts.md](../docs/api/contracts.md) | Обновлён вместе с контрактом Client API |
| Same Bank | `same-bank/src/main` | Фактические маршруты `/v1/clients/{clientId}/...`, `X-Service-Token`, `amount/type/merchantName`; подтверждение — Java-тесты и PM-15/16/23. `docs/api` не изменялась |
| Same Notification Service | `same-notification/src/main` | Фактические 202/400/401/503, необязательный Idempotency-Key, `/test/delivered`; подтверждение — тесты и PM-22. `docs/api` не изменялась |
| Реализация | `backend/src/main`, `same-bank/src/main`, `same-notification/src/main` | Контроллеры, DTO, сервисы, репозитории, Flyway V1–V13 |
| Автотесты | `backend/src/test`, `same-bank/src/test`, `same-notification/src/test`, `performance-tests/src/test` | JUnit 5/6, Testcontainers, MockMvc, Mockito, Allure |

**Основной OpenAPI — `api-contract/openapi.yaml`.** Он раздаётся контейнером `api-contract` и проверен фактическим кодом/тестами. Каталог `docs/api` по прямому указанию пользователя не входит в зону работы и оставлен без изменений; его устаревшие копии не должны использоваться как источник истины.

## 2. Фактический объём и результаты на 21.12.2026

| Показатель | Результат |
|---|---|
| Backend unit (без тега `integration`) | **179 тестов**, 0 падений |
| Backend integration (Testcontainers PostgreSQL 16, тег `integration`) | **74 теста**, 0 падений |
| Same Bank unit/API | **36 тестов**, 0 падений |
| Same Notification unit/API | **10 тестов**, 0 падений |
| Итого покрываемые Java-модули | **299 тестов**, 0 падений |
| Performance module unit | **11 тестов**, 0 падений; Gatling-сценарии компилируются |
| JaCoCo Combined backend | 7772/7772 instructions, 504/504 branches, 1449/1449 lines, 351/351 methods, 108/108 classes — **100%** |
| JaCoCo Combined same-bank | 944/944, 90/90, 156/156, 35/35, 11/11 — **100%** |
| JaCoCo Combined same-notification | 156/156, 12/12, 25/25, 9/9, 5/5 — **100%** |
| Aggregate Combined | 8872/8872 instructions, 606/606 branches, 1630/1630 lines, 395/395 methods, 124/124 classes — **100%** |
| JaCoCo thresholds | 100% по пяти счётчикам в каждом модуле и aggregate, `failOnViolation=true`, входит в `check`/`build` |
| Postman/Newman | **24 коллекции, 234 запроса, 446 проверок**, полный прогон `run --reset --push-test --scheduler-test` — 0 падений |
| Flyway | V1–V13, PostgreSQL 16; интеграционный тест миграций и реальный стек Compose |
| OpenAPI | Redocly lint `api-contract/openapi.yaml`: valid, 0 errors; `docs/api` не изменялся/не является зоной работы |
| CI | `ci.yml` (Java/Allure/JaCoCo/агрегат), `postman-newman.yml` (структура+env+Compose+Flyway+Newman+логи), `db-migration.yml`, отдельный `performance-smoke.yml` только smoke |

## 3. Пирамида и уровни

| Уровень | Что проверяет | Где | Запуск |
|---|---|---|---|
| Unit/component | Формулы и ветви, DTO-преобразования, валидация, JWT, rate limiter, контроллеры/фильтры на моках, репозитории с моками | `*Test` | `./gradlew test` |
| Integration | Реальная PostgreSQL 16 через Testcontainers: Flyway V1–V13, CRUD, ограничения, блокировки, гонки, идемпотентность, SQL-запросы, история, лимиты | `*IntegrationTest`, тег `integration` | `./gradlew :backend:integrationTest` |
| System/E2E API | Сквозные сценарии через HTTP Compose: auth, бюджет, цели, импорт/синхронизация, классификация, уведомления, push, scheduler, Same Bank upsert/faults | 24 Postman-коллекции через Newman | `node scripts/qa-run.mjs run --reset --push-test --scheduler-test` |
| Smoke | Быстрый критический путь: health, login/me, категории, создание/чтение цели, синхронизация, бюджет, дашборд, уведомления | первые 9 коллекций (`npm run qa:smoke`) | `postman`: `npm run qa:smoke` |
| Regression | Полный набор бизнес-правил и границ: 04–23 включая негативные, идемпотентность, конкурентность, scheduler, push | `npm run qa:regression` = полный прогон | `postman`: `npm run qa:regression` |
| Performance | Реальные HTTP-маршруты, read-only closed model и ограниченные write-сценарии | `performance-tests` (Gatling 3.17, Java 25) | `:performance-tests:gatlingRun`, не входит в PR `build` |
| Contract | YAML parse/lint основного `api-contract/openapi.yaml`, соответствие реальным контроллерам/DTO; статическая проверка Postman scripts/env | Redocly + `check-collections`/`check-environment` | локально/CI |

## 4. Smoke vs Regression

**Smoke** (`npm run qa:smoke`) намеренно короткий и не заменяет регресс: `00 health → 01 login (включая 429) → 02 me → 03 categories → 04 goals create → 08 sync → 12 budgets create → 17 dashboard → 18 notifications`. Он проверяет доступность приложения, JWT, основные чтения и критические команды.

**Regression** (`npm run qa:regression`) — полный прогон 24 коллекций с `--reset --push-test --scheduler-test`: все позитивные/негативные сценарии, границы, идемпотентность, version-conflict, импорт, классификация, лимиты 80/100, история, Same Bank upsert/faults/delay, push retries и scheduler. Assertions не ослаблены: проверяются точные статусы, поля, суммы и причины ошибок.

## 5. Ключевые проверяемые бизнес-правила

- **Деньги:** все суммы Client API в minor units (копейки); распределение бюджета в целых basis points (сумма 10000), лимиты и прогресс — floor; финансовые вычисления покрыты unit/integration.
- **Goals:** `GoalCreate{name,targetMinor,deadline}`, обязательный `Idempotency-Key`; список — массив; статусы `ACTIVE/ACHIEVED/OVERDUE`; дедлайн «сегодня» разрешён; остаток/прогресс/рекомендуемый платёж по календарным месяцам; пополнение только активной цели, сверх остатка — 422, конфликт ключа — 409; повтор — 201 с тем же телом ответа; конкурентные пополнения/создание проверены реальными блокировками.
- **Transactions:** `Operation` = `amountMinor`, `direction` (`DEBIT/CREDIT`), `category` объект/null, `merchant/mcc` опциональны, `version`; `limit` 1..100, подписанный `EventCursor` с TTL и 410; фильтры `type/categoryId` удалены из публичного контракта.
- **Sync:** статусы `COMPLETE/PARTIAL/FAILED`; счётчики `received/added/skipped/rejected/unprocessed/changedDuplicates/classificationFailed`; дедупликация, изменённые дубли, повторный курсор, частичная ошибка, scheduler.
- **Budgets/Categories/Dashboard/Notifications/History/Classifier:** распределение, optimistic locking, 80/100, push retries, история снимков, приоритеты правил, отсутствие дублей.
- **Auth:** JWT, 401/403, login rate limit 5/60с на клиентский ключ (`X-Forwarded-For`/IP), 429 + `Retry-After`; сброс/истечение окна проверены unit и integration.
- **Same Bank:** реальные маршруты `/v1/clients/{clientId}/users/{externalUserId}/transactions`, `X-Service-Token`, scoping клиентов; исправлено затенение демо-набора при первом клиентском upsert — копия 120 демо-операций сохраняется в namespace клиента, upsert идемпотентен и изолирован от другого клиента.
- **Same Notification:** 202/400 REJECTED/401/503 UNAVAILABLE + Retry-After, необязательный Idempotency-Key, журнал `/test/delivered`, отсутствие дублей.

## 6. JaCoCo: три отчёта

| Уровень | Задача | Артефакты |
|---|---|---|
| Unit | `jacocoUnitTestReport`, `jacocoAggregateUnitReport` | `<module>/build/reports/jacoco/unit/{html,xml}`, `build/reports/jacoco/aggregate/unit/` |
| Integration | `jacocoIntegrationTestReport`, `jacocoAggregateIntegrationReport` | `backend/build/reports/jacoco/integration/`, `build/reports/jacoco/aggregate/integration/`; same-bank/same-notification не имеют БД и integration-тестов |
| Combined | `jacocoTestReport`, `jacocoAggregateReport`, `coverage` | `<module>/build/reports/jacoco/combined/`, `build/reports/jacoco/aggregate/combined/` |

Unit-only backend: 3628/7772 instructions (46.68%), 343/504 branches (68.06%), 717/1449 lines (49.48%), 157/351 methods (44.73%), 74/108 classes (68.52%). Integration-only backend: 7069/7772 (90.95%), 365/504 (72.42%), 1304/1449 (89.99%), 336/351 (95.73%), 106/108 (98.15%). Это показывают отдельные отчёты; **100% достигается только Combined** — unit и integration дополняют друг друга. Aggregate Unit/Integration — 53.29%/79.68% instructions соответственно; Aggregate Combined — 100% по всем пяти счётчикам.

Пороги: **100%** по INSTRUCTION, BRANCH, LINE, METHOD, CLASS, `failOnViolation=true` в каждом модуле (`jacocoTestCoverageVerification`) и в aggregate (`jacocoAggregateCoverageVerification`). Непокрытых классов/ветвей не осталось; исключения production-кода не применялись.

## 7. CI и воспроизведение

```powershell
./gradlew clean coverage :performance-tests:test :performance-tests:gatlingClasses
./gradlew allureReport :performance-tests:test
cd postman; node scripts/check-collections.mjs; node scripts/check-environment.mjs
node scripts/qa-run.mjs run --reset --push-test --scheduler-test --out reports/final
# валидация основного OpenAPI: npx.cmd --yes @redocly/cli@2.21.0 lint api-contract/openapi.yaml
```

- `ci.yml`: JDK 25, `./gradlew clean build --continue` один раз запускает unit + integration + 100% проверки; затем always `jacoco*Report` и `allureReport` без повторных тестов; публикует aggregate + отдельные unit/integration/combined отчёты, JUnit XML, Allure.
- `postman-newman.yml`: проверка collections scripts + environment, `.env` из example, Compose build/up, Flyway query, полный `qa-run.mjs run --reset --push-test --scheduler-test`, логи при падении, артефакты, always `docker compose down -v`.
- `performance-smoke.yml`: только `smoke` на изолированном performance Compose; тяжёлые `load1000/load5000/load10000` — ручной запуск на выделенном стенде (RUNBOOK).
- `db-migration.yml` сохранён; Flyway V1–V13 проверяются и в Testcontainers, и на Compose.

## 8. Риски и ограничения

1. **Тяжёлые Gatling-профили 1000/5000/10000** настроены и покрыты unit-проверками конфигурации, но фактический нагрузочный прогон требует отдельного выделенного стенда и достаточного heap/распределённых генераторов; локальный результат не выдаётся за capacity-оценку. Фактически на изолированном performance-стеке прошли smoke-прогоны 1 VU: `FullUserJourneySimulation` 330/330 OK, `TransactionSimulation` (limit=5, с next page) 175/175 OK, `GoalSimulation` 10/10 OK, 0 KO.
2. **`audit_events`/`import_runs`** остаются неиспользуемыми legacy-таблицами; текущий Client API не требует их записей, история хранится в `transaction_category_history`, sync — в `transaction_sync_runs`. Это технический долг, не скрытый дефект API.
3. **Same Bank/Notification** — QA-эмуляторы с in-memory состоянием; `qa-run run/ci` пересоздаёт `same-bank` перед прогоном и сбрасывает `same-notification`, чтобы исключить зависимость от предыдущего запуска. `qa-run test` не пересоздаёт контейнеры — используйте `run`.
4. Postman-проверки ориентированы на реальные DTO; поскольку публичные фильтры `type/categoryId` и пагинация целей удалены из клиентского API, устаревшие проверки заменены актуальными проверками `direction`, `limit` 1..100, `nextCursor`, массива целей и `Idempotency-Key`, а не удалены без замены.
