# Тест-кейсы very-smart-budget

> **Актуализировано:** 22.12.2026, ветка `feature/registration-test`.
> **Основание:** текущие контроллеры/DTO, Flyway V1–V13, [основной OpenAPI](../api-contract/openapi.yaml), [contracts.md](../docs/api/contracts.md), реальный Newman-прогон `postman/reports/qa-art` и JaCoCo Combined. Контракт API в рамках аудита регистрации не изменялся.

## 1. Статусы и правила

- ✅ — реализовано и подтверждено автоматическим тестом (Postman/Newman и/или Java integration);
- 🟡 — проверяется частично/косвенно (например, SQL-состояние или только unit);
- ⛔ — вне реализованного объёма/контракта.
- Устаревшие проверки удалённых возможностей не считаются дефектами: `GET /v1/goals` теперь массив без `status/limit/cursor`; `GET /v1/transactions` не имеет фильтров `type/categoryId`, `limit` — 1..100; Goal DTO — `name/targetMinor/deadline`, `GoalView` — `targetMinor/savedMinor/remainingMinor/progressBasisPoints/deadline/remainingMonths/recommendedMonthlyMinor/status`.

## 2. API-кейсы

### 2.1 Auth/JWT/Rate limit

| ID | Проверка | Ожидаемый результат | Статус | Автотест |
|---|---|---|---|---|
| AUTH-01 | Успешный вход, верхний регистр логина | 200, `accessToken/tokenType=Bearer/expiresInSeconds`, `Cache-Control: no-store`, `/me` принимает JWT | ✅ | PM-01, PM-02; `AuthServiceTest`, `AuthenticationApiIntegrationTest` |
| AUTH-02 | Неверный пароль, пустой логин, битый/просроченный/поддельный JWT, Basic вместо Bearer | 401 `UNAUTHORIZED`; без раскрытия существования пользователя | ✅ | PM-01/02; `AuthServiceTest`, `JwtServiceTest`, `JwtAuthenticationFilterTest` |
| AUTH-03 | Rate limit логина | 5 попыток на пару `IP + нормализованный login` в 60 с; общий лимит IP — 60 запросов в 60 с; 6-я попытка — 429 `RATE_LIMITED` + `Retry-After>0`; окно скользит, после истечения доступ восстановлен; ключи очищаются, размер таблицы ограничен | ✅ | `LoginRateLimiterTest`, `SlidingWindowRateLimiterTest`, `AuthRateLimitIntegrationTest`, PM-01 (05–10) |
| AUTH-04 | Успешная регистрация нового пользователя | 201 + JWT, `Cache-Control: no-store`; пользователь сохранён в PostgreSQL; BCrypt cost 12, хеш не равен паролю; email приведён к `strip().toLowerCase(Locale.ROOT)`; создано 6 стартовых EXPENSE-категорий; `/v1/auth/me` и `/v1/categories` доступны с полученным JWT | ✅ | PM-24 (01, 07–10); `AuthServiceTest`, `RegisterRequestTest`, `AuthenticationApiIntegrationTest` |
| AUTH-05 | Валидация регистрации | Некорректный/пустой email — 400; пустой, пробельный, короче 12 code points или длиннее 72 UTF-8 байт пароль — 400 (`INVALID_PASSWORD_LENGTH`); границы 12 code points и 72 байта допустимы; неизвестные поля (включая `role`) — 400; пароль/хеш/токен не попадают в тело ответа и `toString()` DTO | ✅ | PM-24 (03–06); `RegisterRequestTest`, `AuthServiceTest`, `AuthenticationApiIntegrationTest`, `AuthControllerTest` |
| AUTH-06 | Дубликат и конкурентная регистрация | Повторный email (в том числе в другом регистре) — 409 `EMAIL_ALREADY_EXISTS`; параллельные запросы с одним email создают ровно одного пользователя и 6 категорий, остальные получают 409; хеш существующего пользователя не меняется | ✅ | PM-24 (02, 11); `AuthenticationApiIntegrationTest.concurrentRegistrationCreatesSingleUser`, `AuthServiceTest` |
| AUTH-07 | Атомарность регистрации и стартовые категории | При ошибке создания категорий пользователь и все изменения откатываются (транзакция), повторная регистрация после устранения ошибки успешна; повторный вызов создания категорий не создаёт дублей и работает при наличии пользовательской категории | ✅ | `AuthenticationApiIntegrationTest.rollsBackUserWhenStarterCategoryCreationFails`, `starterCategoriesAreIdempotent`, `AuthServiceTest` |
| AUTH-08 | Заблокированный и удалённый пользователь | Вход с верным паролем — 401 `UNAUTHORIZED`; ранее выданный JWT отклоняется на защищённых endpoint; повторная регистрация того же email — 409, статус в БД не меняется | ✅ | `AuthenticationApiIntegrationTest.blockedAndDeletedUsersAreRejected`, `UserRepositoryIntegrationTest`, `AuthServiceTest` |
| AUTH-09 | Определение IP для rate limiting | `X-Forwarded-For` игнорируется по умолчанию; принимается только от peer из `APP_RATE_LIMIT_TRUSTED_PROXIES`; цепочка разбирается справа налево, подставленный левый адрес не обходит лимит; некорректный заголовок не доверяется | ✅ | `ClientIpResolverTest`, `AuthControllerTest`, `AuthRateLimitIntegrationTest.spoofedForwardedFor*` |
| AUTH-10 | Rate limit регистрации | 5 попыток на IP в 60 с; 6-я — 429 `RATE_LIMITED` + `Retry-After>0`; подмена `X-Forwarded-For` не обходит лимит | ✅ | PM-24 (12); `AuthRateLimitIntegrationTest.sixthRegistrationWithinWindowReturns429WithRetryAfter`, `AuthControllerTest` |

### 2.2 Goals

| ID | Проверка | Ожидаемый результат | Статус | Автотест |
|---|---|---|---|---|
| TRGT-01 | Создать цель `{name,targetMinor,deadline}` + `Idempotency-Key` | 201; `ACTIVE`, saved=0, remaining=target, progress=0 | ✅ | PM-04-01; `GoalServiceIntegrationTest`, `GoalApiIntegrationTest` |
| TRGT-02 | Схема: пустое/null имя, targetMinor null/0/отрицательный, отсутствует deadline | 400 `INVALID_REQUEST`, `details[].field` | ✅ | PM-04-02/03, `GoalServiceTest`, `GoalApiIntegrationTest` |
| TRGT-03 | Дедлайн вчера / сегодня / будущее | вчера — 422 `VALIDATION_FAILED` reason `DEADLINE_IN_PAST`; сегодня и позже разрешены; часовой пояс `app.time-zone` | ✅ | PM-04-04; `GoalServiceTest`, `GoalServiceIntegrationTest` |
| TRGT-04 | `Idempotency-Key` обязателен (1..128); повтор того же тела и конфликт тела | без/пустой/слишком длинный — 400; повтор — 201 с тем же `id`; другой target/имя с тем же ключом — 409 | ✅ | PM-04-05..07; `GoalServiceIntegrationTest`, `GoalServiceRaceIntegrationTest` |
| TRGT-05 | Список и чтение | `GET /v1/goals` — массив всех своих целей; `GET /v1/goals/{id}` — GoalView; чужая/несуществующая — 404; без JWT — 401 | ✅ | PM-05/06; `GoalServiceIntegrationTest`, `GoalApiIntegrationTest` |
| TRGT-06 | Прогресс и статусы | floor basis points; `ACHIEVED` при saved>=target (progress 10000, recommended 0); `OVERDUE` после дедлайна недостигнутая (remainingMonths 0, recommended null); активная — календарные месяцы, взнос ceil(remain/max(1,n)) | ✅ | PM-05-06..08; `GoalServiceIntegrationTest` |
| TRGT-07 | Пополнение `{amountMinor}` + Idempotency-Key | 201; `ContributionResult{contributionId,amountMinor,createdAt,goal}`; saved растёт атомарно; повтор — 201 тот же contributionId; ключ с другим телом — 409; сумма null/<=0 — 400 | ✅ | PM-07-01..13; `GoalServiceIntegrationTest`, `GoalServiceRaceIntegrationTest` |
| TRGT-08 | Превышение остатка, завершённая/просроченная цель | 422 `VALIDATION_FAILED`: `AMOUNT_EXCEEDS_REMAINING` / `GOAL_NOT_ACTIVE`, без частичных изменений; конкурентные пополнения — ровно одно успешно | ✅ | PM-07-04..06/15/16; `GoalServiceRaceIntegrationTest`, `GoalServiceIntegrationTest` |
| TRGT-09 | Цель без дедлайна (legacy nullable колонка) | остаётся ACTIVE, remainingMonths=0, рекомендованный платёж = остаток, пополнение допустимо | ✅ | `GoalServiceIntegrationTest.handlesLegacyGoalWithoutDeadline` |

### 2.3 Budgets / Categories / Dashboard / Limits

| ID | Проверка | Ожидаемый результат | Статус | Автотест |
|---|---|---|---|---|
| BUD-01 | Создание бюджета месяца, income, allocations 10000 bp | 201, version=1, RUB, limitMinor сумма = plannedIncomeMinor, floor/детерминированный remainder | ✅ | PM-12; `BudgetLogicTest`, `BudgetServiceIntegrationTest` |
| BUD-02 | Сумма долей !=10000, дубли/недоступная/чужая категория, отрицательные значения | 422 с reason `SHARES_TOTAL_NOT_100_PERCENT`/`DUPLICATE_CATEGORY`/`CATEGORY_UNAVAILABLE`; схема — 400 | ✅ | PM-14; `BudgetLogicTest`, `BudgetServiceIntegrationTest` |
| BUD-03 | GET/PUT бюджета, optimistic version | 200; новая версия и лимиты; устаревшая версия — 409; чужой/нет — 404; PUT только текущего месяца, иначе 422 `BUDGET_MONTH_LOCKED` | ✅ | PM-13/14; `BudgetServiceIntegrationTest`, `BudgetControllerTest` |
| BUD-04 | Создание с обязательным Idempotency-Key | повтор — тот же бюджет; иное тело/ключ — 409; отсутствующий/пустой ключ — 400 | ✅ | PM-12; `BudgetServiceIntegrationTest`, `BudgetFlowIntegrationTest` |
| DSH-01 | Dashboard месяца | `{month,currency,budget,totalSpentMinor,uncategorizedSpentMinor,categories,topExpenses}`; без бюджета budget=null; пустой месяц — нули; total = категории + без категории | ✅ | PM-17; `BudgetFlowIntegrationTest`, `DashboardControllerTest` |
| DSH-02 | Доход/не-POSTED/CREDIT не считаются расходами; top-10 по amountMinor, времени, id | total меняется только от DEBIT POSTED EXPENSE; topExpenses — Operation, category null допустим | ✅ | PM-17; `BudgetFlowIntegrationTest` |
| ALR-01..16 | Границы 80/100%, повторное пересечение, переход 79.99→80.00, 80.01, 100%, оба порога, смена лимита/категории, нулевой лимит, новый период | точные снимки, один алерт на (user,category,month,threshold), 100% подавляет 80%; `objectUrl` nullable после удаления | ✅ | PM-18/19; `BudgetLimitServiceTest`, `BudgetFlowIntegrationTest`, `NotificationRepositoryIntegrationTest` |

### 2.4 Transactions / Sync / Same Bank / Classifier / History

| ID | Проверка | Ожидаемый результат | Статус | Автотест |
|---|---|---|---|---|
| TXN-01 | `GET /v1/transactions?month&limit&cursor` | Operation DTO: amountMinor/direction/description/category(объект|null)/version, optional merchant/mcc; лимит 1..100; `limit` в ответе отсутствует | ✅ | PM-09/10; `TransactionControllerTest`, `TransactionQueryIntegrationTest` |
| TXN-02 | Курсор/пагинация | подписанный scope cursor, без дублей, `nextCursor=null` в конце; битый — 400 `INVALID_REQUEST`; истёкший — 410 `CURSOR_EXPIRED`; фильтры type/categoryId не являются частью публичного API | ✅ | PM-09; `EventCursorTest`, `TransactionQueryIntegrationTest` |
| TXN-03 | Ручная смена категории `{categoryId,version}` | 200 `{transaction,affectedCategories}`; версия+1; повтор той же категории — no-op; старая версия — 409; недоступная категория — 422; чужая/нет — 404 | ✅ | PM-11; `CategoryAssignmentServiceTest`, `BudgetFlowIntegrationTest` |
| SYNC-01 | Ручной sync и scheduler | статусы `COMPLETE/PARTIAL/FAILED`; счётчики received/added/skipped/rejected/unprocessed/changedDuplicates/classificationFailed; повтор не дублирует | ✅ | PM-08/23; `TransactionSyncServiceTest`, `TransactionSyncIntegrationTest`, `SyncSchedulerTest` |
| SYNC-02 | Внешний банк: 500/задержка/повторный cursor/невалидные записи/частичный импорт | 500 → FAILED без потерь; восстановление; repeated cursor → FAILED; 3 валидные + 4 невалидные → PARTIAL; rollback/запись ошибок | ✅ | PM-08/20/23; `SameBankClientTest`, `TransactionSyncServiceTest`, `TransactionSyncRepositoryIntegrationTest` |
| BANK-01 | Same Bank реальные маршруты `/v1/clients/{clientId}/users/{externalUserId}/transactions`, `/test/clients/...`, `/test/faults` | без/чужой `X-Service-Token` → 401/403; limit 1..200; некорректный month/cursor → 400; unknown user → 404; fault modes HTTP_500/DELAY/count/externalUserId | ✅ | PM-15/16/23; `BankControllerTest`, `BankStoreTest`, `ServiceTokenFilterTest`, `SameBankPropsTest` |
| BANK-02 | Клиентский upsert для seeded пользователя | первый upsert копирует 120 демо-операций в namespace клиента, добавляет/заменяет по id; другой клиент не видит чужие изменения | ✅ | `BankControllerTest.upsertPreservesSeededOperationsInClientNamespace`, PM-16 |
| CLS-01 | Автоклассификация при импорте | приоритет MERCHANT_EQUALS → MCC_EQUALS → DESCRIPTION_CONTAINS → priority/id; регистр/пробелы; неактивная категория → CATEGORY_UNAVAILABLE, остаётся null | ✅ | PM-20; `OperationClassifierTest`, `CategoryAssignmentServiceTest`, `BudgetFlowIntegrationTest` |
| CLS-02 | Повторный импорт/изменённый дубль/ручная категория | ручная категория не перезаписывается; changed duplicate отражается в счётчике; повтор не создаёт записей/истории | ✅ | PM-20; `TransactionSyncIntegrationTest`, `BudgetFlowIntegrationTest` |
| HIST-01 | История категорий | `GET /v1/transactions/{id}/history`, `GET /v1/history`, `GET /v1/history/{eventId}`; summary-курсор; detail содержит снимки previous/new, initiator USER, objectUrl; чужая история 404 | ✅ | PM-21; `HistoryRepositoryIntegrationTest`, `BudgetFlowIntegrationTest` |

### 2.5 Notifications / Push / Same Notification

| ID | Проверка | Ожидаемый результат | Статус | Автотест |
|---|---|---|---|---|
| NTF-01 | `GET /v1/notifications`, `GET /v1/notifications/{id}` | страница EventCursor 1..100; summary id/type/text/createdAt; detail + month/category snapshot/spentMinor/limitMinor/currency/objectUrl; чужие/нет 404; без JWT 401 | ✅ | PM-18; `NotificationTest`, `PushWorkerTest`, `NotificationRepositoryIntegrationTest` |
| NTF-02 | PushWorker | 202 ACCEPTED сохраняет deliveryRequestId; 429/5xx/network/INVALID_ACK ретраи с тем же ключом и задержками 1/4с; 4xx REJECTED без ретраев; NO_RECIPIENT → FAILED, уведомление остаётся в API | ✅ | PM-22; `PushWorkerTest` |
| PUSH-01 | Same Notification реальный сервис | валидный Bearer + body → 202 `{status,notificationId,deliveryRequestId}`; тот же Idempotency-Key → тот же id; без ключа — новый id; fail → 503 `UNAVAILABLE` + Retry-After; reject → 400 REJECTED; неверный Bearer → 401; `/test/delivered` только принятые | ✅ | PM-22; `PushControllerTest`, `NotifierApplicationTest` |

## 3. Smoke-набор

| Smoke ID | Сценарий | Критерий |
|---|---|---|
| SMK-01 | Health backend/Same Bank | 200, `status=UP` |
| SMK-02 | Login + JWT `/me` | 200, Bearer JWT, no-store |
| SMK-03 | 401/403/429 auth-защита | точные коды; лимит логина возвращает Retry-After |
| SMK-04 | Категории | 200, массив, есть EXPENSE |
| SMK-05 | Создание и чтение цели | 201 + 200 GoalView |
| SMK-06 | Синхронизация Same Bank | 200 COMPLETE для демо-месяца |
| SMK-07 | Создание/чтение бюджета | 201 + 200, суммы в minor units |
| SMK-08 | Dashboard и уведомления | 200, структуры и инварианты; массив/страница |

Smoke реализуется `npm run qa:smoke` (`--only 00,01,02,03,04,08,12,17,18`). Он отдельно документирован и не заменяет Regression.

## 4. Regression-набор

`npm run qa:regression` / `node scripts/qa-run.mjs run --reset --push-test --scheduler-test` — все **25** коллекций, **246** запросов, **474** проверки, 0 падений на `postman/reports/qa-art`. Он покрывает все строки таблиц выше, включая негативные и граничные случаи; **assertions не ослаблены**. Для повторяемости `qa-run run/ci` пересоздаёт `same-bank` (in-memory demo state) и сбрасывает same-notification; scheduler-сценарий намеренно использует дату последнего дня месяца, чтобы импортированная операция попадала в limit 100 без нарушения контракта.
