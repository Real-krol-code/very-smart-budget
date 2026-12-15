# Расхождения контракта и кода: статус и план исправлений

**Целевой контракт:** [client-api.openapi.yaml](../docs/api/client-api.openapi.yaml), [contracts.md](../docs/api/contracts.md)  
**Исходный список:** [Test-Cases.md](Test-Cases.md#3-расхождения-контракта-и-реализации-вход-в-дефект-репорт), раздел «Расхождения контракта и реализации» (18 пунктов)

> **Актуализировано:** 15.12.2026, ветка `feature/notif-test`. Проверка выполнена по текущему рабочему дереву. OpenAPI принят за источник истины, как зафиксировано в [Test-Strategy.md](Test-Strategy.md#61-источник-истины-и-фактический-инвентарь).

## 1. Сводка

| Статус | Количество | Пункты |
|---|---:|---|
| ✅ Полностью закрыто | 4 | 8, 9, 10, 11 |
| 🟡 Закрыто частично | 2 | 5, 6 |
| ❌ Сохраняется | 10 | 1, 2, 3, 4, 7, 12, 13, 14, 17, 18 |
| ⚪ Не является расхождением контракт↔код | 2 | 15, 16 |

**Итого:** из 18 пунктов 4 закрыты, 2 закрыты частично, 10 сохраняются полностью, 2 пункта описывают ограничение/решение продукта, а не расхождение контракта с кодом. Реально требуют работы **12 пунктов** (10 полностью + 2 частично).

### Сводная таблица по 18 пунктам

| № | Тема | Статус | Краткий вывод |
|---:|---|---|---|
| 1 | Валидация цели и дедлайн в прошлом | ❌ | `400` + `ValidationErrors` вместо `422` + `Error.details[].reason`; поля запроса не контрактные |
| 2 | Статусы достигнутой и просроченной цели | ❌ | `COMPLETED` вместо `ACHIEVED`, `OVERDUE` не выставляется |
| 3 | Дедлайн «сегодня» | ❌ | Требуется строго будущая дата; используется UTC вместо часовой зоны приложения |
| 4 | Список целей и имена полей | ❌ | Возвращается страница вместо массива; старые имена полей |
| 5 | `Idempotency-Key` для создания цели и пополнения | 🟡 | Пополнение исправлено, создание цели — нет |
| 6 | Пополнение сверх остатка и неактивная цель | 🟡 | Сверх остатка — `422`, неактивная цель всё ещё `409` |
| 7 | Рекомендуемый взнос и оставшиеся месяцы | ❌ | `ceil(days/30)` с минимумом 1 вместо календарных месяцев `n ≥ 0` |
| 8 | Вызов `evaluate` при импорте и перекатегоризации | ✅ | Оба сценария теперь доходят до `evaluate` через `spending.finish` |
| 9 | Notification API и worker | ✅ | API (`/v1/notifications`) и worker реализованы; `PushWorker` включается `APP_PUSH_ENABLED=true` (в docker compose по умолчанию) и работает с Same Notification Service |
| 10 | Дашборд, уведомления, история, клиент push | ✅ | Эндпоинты `/v1/dashboard`, `/v1/notifications`, `/v1/history`, `/v1/transactions/{id}/history` и клиент/worker к Same Notification Service реализованы |
| 11 | Классификатор и правила | ✅ | Классификатор реализован и вызывается при импорте; CRUD правил в контракт не входит |
| 12 | Формат транзакций | ❌ | `GET /transactions` всё ещё возвращает `amount/type/status/...` вместо `amountMinor/direction/...` |
| 13 | Лимит страницы и истёкший курсор | ❌ | `1..200` вместо `1..100`; курсор без срока действия, ошибка `400` вместо `410` |
| 14 | Статусы импорта | ❌ | `SUCCESS/PARTIAL_SUCCESS/FAILED` вместо `COMPLETE/PARTIAL/FAILED` |
| 15 | Доли бюджета в целых базисных пунктах | ⚪ | Контракт и код оба используют целые bp; остаётся продуктовое ограничение |
| 16 | Уведомление при нулевом лимите | ⚪ | Контракт и код согласованы: при нулевом/отсутствующем лимите уведомление не создаётся |
| 17 | `audit_events` и `import_runs` | ❌ | Таблицы созданы, но код в них не пишет |
| 18 | `429` для логина | ❌ | Rate limiting в реализации отсутствует |

## 2. Детальный разбор

### Цели накопления — пункты 1–7

#### №1. Валидация цели и дедлайн в прошлом — ❌ остаётся

**Сейчас:** `GoalService.create` выбрасывает `ValidationException`, контроллер отвечает `400` с телом `{errors:[{field,message}]}`. Контракт требует `422` и формат `Error` с `details[].reason`. Запрос цели всё ещё использует `targetAmount/currency/targetDate` вместо контрактных `targetMinor/deadline`.

**Что исправить:**

- Разделить ошибки схемы (`400`) и нарушения бизнес-правил (`422`: сумма ≤ 0, дедлайн в прошлом и т. п.).
- Возвращать для бизнес-ошибок `Error.details[].reason`, а не `ValidationErrors`.
- Перевести `CreateGoalRequest` на `name`, `targetMinor`, `deadline`.
- Убрать зависимость от неконтрактных полей `currency`, `description`, `targetAmount`, `targetDate` либо явно согласовать их включение в контракт.

**Файлы:** [GoalService.java](../backend/src/main/java/org/example/finance/GoalService.java#L54-L65), [GoalController.java](../backend/src/main/java/org/example/finance/GoalController.java#L79-L83), [GoalDtos.java](../backend/src/main/java/org/example/finance/GoalDtos.java#L12-L13), [client-api.openapi.yaml](../docs/api/client-api.openapi.yaml#L1050-L1069).

#### №2. Статусы цели — ❌ остаётся

**Сейчас:** при достижении цели записывается `COMPLETED`; просрочка вычисляется только как boolean `overdue`, статус `OVERDUE` не выставляется. Контракт ожидает `ACTIVE / ACHIEVED / OVERDUE`.

**Что исправить:**

- Перейти на статусы `ACTIVE / ACHIEVED / OVERDUE`.
- Достигнутая цель должна возвращать `ACHIEVED`, просроченная недостигнутая — `OVERDUE`.
- Добавить миграцию под ограничение `goal_status`: текущая схема допускает `ACTIVE / COMPLETED / PAUSED / CANCELLED`.
- Учесть существующие записи со статусом `COMPLETED` при миграции.

**Файлы:** [GoalService.java](../backend/src/main/java/org/example/finance/GoalService.java#L133-L136), [GoalService.java](../backend/src/main/java/org/example/finance/GoalService.java#L181-L197), [V1__init_schema.sql](../backend/src/main/resources/db/migration/V1__init_schema.sql#L265-L278).

#### №3. Дедлайн «сегодня» — ❌ остаётся

**Сейчас:** условие `!targetDate.isAfter(LocalDate.now(UTC))` отклоняет сегодняшнюю дату. Контракт разрешает дедлайн «сегодня или позже». Дополнительно используется UTC вместо настраиваемой часовой зоны приложения.

**Что исправить:**

- Разрешить `targetDate` равную сегодняшней дате.
- Брать «сегодня» из той же часовой зоны, что и остальные границы месяца/даты приложения.
- Покрыть тестами вчера/сегодня/завтра.

**Файлы:** [GoalService.java](../backend/src/main/java/org/example/finance/GoalService.java#L62-L65).

#### №4. Формат списка и полей целей — ❌ остаётся

**Сейчас:** `GET /v1/goals` возвращает `{items,nextCursor}` вместо массива. Поля ответа не совпадают с контрактом: `targetAmount/currency/targetDate/savedAmount/remainingAmount/progressPercent/daysLeft/monthsLeft/recommendedMonthlyContribution` вместо `targetMinor/savedMinor/remainingMinor/progressBasisPoints/deadline/remainingMonths/recommendedMonthlyMinor/status`; присутствуют лишние `description`, `achieved`, `overdue`.

**Что исправить:**

- `GET /v1/goals` должен возвращать массив целей (если следовать OpenAPI 1.0).
- Переименовать поля во всех ответах целей: создание, чтение, список, пополнение.
- Привести тело пополнения и ответ к контракту: `amountMinor` вместо `amount`, ответ `contributionId/amountMinor/createdAt/goal`.
- Убрать из ответов поля, которых нет в контракте (или согласовать их добавление в OpenAPI).

**Файлы:** [GoalDtos.java](../backend/src/main/java/org/example/finance/GoalDtos.java#L17-L31), [GoalController.java](../backend/src/main/java/org/example/finance/GoalController.java#L48-L62), [client-api.openapi.yaml](../docs/api/client-api.openapi.yaml#L539-L552), [client-api.openapi.yaml](../docs/api/client-api.openapi.yaml#L1287-L1329).

#### №5. `Idempotency-Key` — 🟡 частично

**Сейчас:** для `POST /v1/goals/{goalId}/contributions` заголовок обязателен, идемпотентность реализована через `idempotency_records` (повтор того же тела возвращает сохранённый ответ, другой запрос с тем же ключом — `409`). Для `POST /v1/goals` заголовок не принимается и дедупликации нет.

**Что исправить:**

- Сделать `Idempotency-Key` обязательным для `POST /v1/goals`.
- Сохранять результат создания цели в `idempotency_records` на 24 часа.
- При повторе с тем же телом возвращать сохранённый ответ, при другом теле — `409`.
- Сохранить существующее поведение пополнений и добавить тесты на создание цели.

**Файлы:** [GoalController.java](../backend/src/main/java/org/example/finance/GoalController.java#L41-L77), [GoalService.java](../backend/src/main/java/org/example/finance/GoalService.java#L99-L167).

#### №6. Неактивная цель при пополнении — 🟡 частично

**Сейчас:** превышение остатка уже даёт `422`; неактивная/завершённая цель всё ещё даёт `409`. Контракт ожидает `422` для обоих случаев.

**Что исправить:**

- Для неактивной/завершённой цели возвращать `422` с причиной `GOAL_NOT_ACTIVE` (или аналогичной из контракта).
- Проверку превышения остатка оставить `422`.
- Добавить тесты на обе ветки и на отсутствие частичных изменений.

**Файлы:** [GoalService.java](../backend/src/main/java/org/example/finance/GoalService.java#L116-L124).

#### №7. Рекомендуемый взнос и оставшиеся месяцы — ❌ остаётся

**Сейчас:** `monthsLeft = max(1, ceil(days / 30.0))`. Контракт требует минимальное `n ≥ 0`, при котором `today.plusMonths(n)` достигает дедлайна; после дедлайна — `0`. Для просроченной недостигнутой цели рекомендуемый взнос должен быть `null`, а сейчас он рассчитывается.

**Что исправить:**

- Переписать расчёт `remainingMonths` по календарным месяцам.
- Рекомендуемый взнос считать по `max(1, n)` с округлением вверх до копейки.
- Достигнутая цель: взнос `0`; просроченная недостигнутая: `null`.
- Покрыть тестами границы месяцев, день дедлайна и просрочку.

**Файлы:** [GoalService.java](../backend/src/main/java/org/example/finance/GoalService.java#L186-L194).

### Транзакции и пагинация — пункты 12–13

#### №12. Формат транзакций — ❌ остаётся

**Сейчас:** `GET /v1/transactions` и `GET /v1/transactions/{id}` возвращают старую `TransactionView` с полями `amount`, `type`, `status`, `merchantName`, `mcc`, `classificationMethod`, `categoryId`, `categoryName`, `source`, `importedAt`. Контракт ожидает `amountMinor` (целое число копеек), `direction`, `description`, `category` как объект или `null`, `version`, опциональные `merchant`/`mcc`. Страница дополнительно содержит `limit`, которого нет в контрактной схеме.

**Что исправить:**

- Перевести ответы `GET /v1/transactions` и `GET /v1/transactions/{id}` на контрактную модель `Transaction`.
- Убрать лишнее поле `limit` из `TransactionPage`.
- Сохранить контрактный формат ответа `PUT /v1/transactions/{id}/category` и `topExpenses` в дашборде, который уже использует `Operation`.
- Добавить контрактный тест на JSON-схему ответа.

**Файлы:** [TransactionDtos.java](../backend/src/main/java/org/example/finance/TransactionDtos.java#L18-L42), [TransactionController.java](../backend/src/main/java/org/example/finance/TransactionController.java#L33-L92), [TransactionRepository.java](../backend/src/main/java/org/example/finance/TransactionRepository.java#L15-L43), [client-api.openapi.yaml](../docs/api/client-api.openapi.yaml#L1225-L1270).

#### №13. Лимит страницы и истёкший курсор — ❌ остаётся

**Сейчас:** в `TransactionController` и `GoalController` лимит страницы `1..200` вместо `1..100`. Для транзакций курсор не имеет срока действия: невалидный/устаревший курсор даёт `400`, а контракт требует `410 CURSOR_EXPIRED` для истёкшего. В целях аналогично. Новые notifications/history уже используют `EventCursor` с `1..100` и `410`.

**Что исправить:**

- Ограничить `limit` транзакций диапазоном `1..100`.
- Реализовать срок действия курсора и различать невалидный (`400`) и истёкший (`410`) курсор.
- Переиспользовать [EventCursor.java](../backend/src/main/java/org/example/common/api/EventCursor.java#L37-L61) либо реализовать аналогичную подписанную схему для транзакций.
- Для целей: если список становится массивом по контракту — убрать пагинацию; если пагинация остаётся — привести лимит и курсор к тем же правилам.

**Файлы:** [TransactionController.java](../backend/src/main/java/org/example/finance/TransactionController.java#L57-L62), [TransactionQueryService.java](../backend/src/main/java/org/example/finance/TransactionQueryService.java#L57-L77), [GoalController.java](../backend/src/main/java/org/example/finance/GoalController.java#L53-L55), [GoalService.java](../backend/src/main/java/org/example/finance/GoalService.java#L83-L86).

### Синхронизация — пункт 14

#### №14. Статусы и поля импорта — ❌ остаётся

**Сейчас:** статусы синхронизации — `SUCCESS / PARTIAL_SUCCESS / FAILED`; контракт ожидает `COMPLETE / PARTIAL / FAILED`. Поля результата также отличаются: `fetched / inserted / updated / unchanged / invalid / failed / classificationFailed` вместо контрактных `received / added / skipped / rejected / unprocessed / changedDuplicates / classificationFailed`.

**Что исправить:**

- Заменить enum статусов и маппинг на контрактные значения.
- Привести `SyncResult`/`ImportResult` к контрактным именам полей и семантике счётчиков.
- Обновить `transaction_sync_runs`: CHECK-ограничение в `V9` сейчас допускает только старые статусы; нужна миграция.
- Обновить Postman и Java-тесты, проверяющие статусы и счётчики.

**Файлы:** [TransactionSyncService.java](../backend/src/main/java/org/example/finance/TransactionSyncService.java#L22-L36), [TransactionSyncService.java](../backend/src/main/java/org/example/finance/TransactionSyncService.java#L173-L184), [TransactionSyncRepository.java](../backend/src/main/java/org/example/finance/TransactionSyncRepository.java#L70-L101), [V9__align_transaction_sync.sql](../backend/src/main/resources/db/migration/V9__align_transaction_sync.sql#L7-L56).

### Аудит и импорт — пункт 17

#### №17. `audit_events` и `import_runs` не используются — ❌ остаётся

**Сейчас:** таблицы `audit_events` и `import_runs` создаются миграциями, но в Java-коде нет обращений к ним. Синхронизация пишет в `transaction_sync_runs`, история изменений категорий — в `transaction_category_history`.

**Что исправить:**

- Выбрать один источник истины по запускам импорта: `import_runs` или `transaction_sync_runs`.
- Если аудит требуется контрактом — писать события в `audit_events` при изменении категории и других аудируемых действиях.
- Если таблицы не нужны — удалить их миграциями или явно зафиксировать, что они не используются, и убрать соответствующие ожидания из QA-документации.
- Убрать дублирование между `import_runs` и `transaction_sync_runs`.

**Файлы:** [V1__init_schema.sql](../backend/src/main/resources/db/migration/V1__init_schema.sql#L370-L386), [V8__add_idempotency_and_import_runs.sql](../backend/src/main/resources/db/migration/V8__add_idempotency_and_import_runs.sql#L25-L62).

### Логин — пункт 18

#### №18. Rate limiting для логина — ❌ остаётся

**Сейчас:** `POST /v1/auth/login` не имеет ограничения частоты запросов. В OpenAPI для него описан `429` с заголовком `Retry-After`, но в коде ни фильтра, ни зависимости для rate limiting нет.

**Что исправить:**

- Добавить ограничение частоты попыток логина.
- Возвращать `429` с `Retry-After` и телом `Error` в формате контракта.
- Добавить тесты: исчерпание лимита, восстановление после окна, отсутствие влияния на другие эндпоинты.

**Файлы:** [AuthController.java](../backend/src/main/java/org/example/auth/api/AuthController.java#L25-L32), [SecurityConfig.java](../backend/src/main/java/org/example/auth/security/SecurityConfig.java#L40-L50), [client-api.openapi.yaml](../docs/api/client-api.openapi.yaml#L65-L78).

## 3. Уже закрытые пункты

| № | Что подтверждено |
|---:|---|
| 8 | И импорт, и ручная перекатегоризация вызывают `spending.finish` → `BudgetLimitService.evaluate`. См. [CategoryAssignmentService.java](../backend/src/main/java/org/example/finance/CategoryAssignmentService.java#L37-L89), [TransactionImportService.java](../backend/src/main/java/org/example/finance/TransactionImportService.java#L39-L54), [SpendingService.java](../backend/src/main/java/org/example/budget/SpendingService.java#L77-L86). |
| 9 | Есть `GET /v1/notifications`, `GET /v1/notifications/{id}` и worker доставки; Same Notification Service поднят в compose, worker включён `APP_PUSH_ENABLED=true` по умолчанию. См. [NotificationController.java](../backend/src/main/java/org/example/notification/NotificationController.java#L23-L39), [PushWorker.java](../backend/src/main/java/org/example/notification/PushWorker.java#L41-L105). |
| 10 | Есть `/v1/dashboard`, `/v1/notifications`, `/v1/history`, `/v1/history/{id}`, `/v1/transactions/{id}/history` и worker к Same Notification Service. См. [DashboardController.java](../backend/src/main/java/org/example/budget/DashboardController.java#L21-L56), [NotificationController.java](../backend/src/main/java/org/example/notification/NotificationController.java#L12-L39), [HistoryController.java](../backend/src/main/java/org/example/finance/HistoryController.java#L26-L56). |
| 11 | Классификатор реализован и вызывается при импорте. См. [OperationClassifier.java](../backend/src/main/java/org/example/budget/OperationClassifier.java#L24-L47), [CategoryAssignmentService.java](../backend/src/main/java/org/example/finance/CategoryAssignmentService.java#L68-L89). |


## 4. Пункты, которые не являются расхождением контракт↔код

### №15. Доли бюджета в целых базисных пунктах

Код использует `Integer shareBasisPoints` и сумму `10000`: [Share.java](../backend/src/main/java/org/example/budget/Share.java#L11-L14), [BudgetCalculator.java](../backend/src/main/java/org/example/budget/BudgetCalculator.java#L15-L16). OpenAPI также требует целое число `0..10000`. Следовательно, расхождения контракта с кодом здесь нет, но ограничение «три равные категории по 33,33% невыразимы» сохраняется. Для его снятия нужно менять продуктовую модель и контракт, например вводить дробные базисные пункты или проценты.

### №16. Уведомление при нулевом лимите

`BudgetLimitService.crossed` возвращает `null` при отсутствующем или нулевом лимите: [BudgetLimitService.java](../backend/src/main/java/org/example/budget/BudgetLimitService.java#L59-L63). БД требует `limit_amount > 0`: [V7__fix_notification.sql](../backend/src/main/resources/db/migration/V7__fix_notification.sql#L25-L26). Контракт тоже говорит, что при нулевом или отсутствующем новом лимите проверка заканчивается. Поведение согласовано. Если уведомления для категории без лимита когда-либо понадобятся, придётся менять и контракт, и ограничение БД.

## 5. План исправлений по приоритетам

1. **Цели (№1–7).** Самый крупный блок несовместимости; пункты связаны через модель запроса/ответа и статусы.
2. **Транзакции (№12–13).** Формат ответа и пагинация.
3. **Синхронизация (№14).** Статусы и поля результата.
4. **Аудит (№17).** Выбрать и оставить один механизм: `audit_events`/`import_runs`/`transaction_sync_runs`.
5. **Логин (№18).** Rate limiting.
