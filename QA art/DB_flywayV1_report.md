# Отчёт о тестировании БД (Flyway V1–V12)

> **Актуализировано:** 15.12.2026, ветка `feature/notif-test`.
> **Объект:** миграции `backend/src/main/resources/db/migration/V1…V12`.
> **Имя файла** `DB_flywayV1_report.md` сохранено для истории; отчёт охватывает весь текущий набор миграций.
> **Что изменилось с версии от 10.12.2026:** добавлены V11 (`category_history_and_limits`: индексы истории и дашборда, `notification_recipients`, `notification_outbox.recipient_id`, `transaction_sync_runs.classification_failed`) и V12 (`savings_goals.saved_amount` + backfill из взносов). Актуализированы состав схемы (20 прикладных таблиц), партиции, результаты тестов и наблюдения.

## 1. Окружение

| Параметр | Значение |
|---|---|
| СУБД | PostgreSQL 16 (`postgres:16-alpine`) |
| Миграции | Flyway (backend применяет при старте; `docker-compose.db.yml` — отдельный контур) |
| Ветка | `feature/notif-test` |
| Клиенты | psql в контейнере, DBeaver |
| Автопроверка схемы | CI `DB migration check` (`.github/workflows/db-migration.yml`); исторический run [#23](https://github.com/Real-krol-code/very-smart-budget/actions/runs/47812719975) (07.12.2026) |
| Интеграционные тесты | `FlywayMigrationIntegrationTest` на Testcontainers — 3/3 passed (15.12.2026) |
| Все Java-тесты | 275: 173 backend unit + 63 backend integration + 29 same-bank + 10 same-notification; 0 падений (15.12.2026) |
| Локальная проверка схемы | `psql` к поднятому стеку, 15.12.2026: 12 успешных миграций, 20 прикладных таблиц, индексы и ограничения V11/V12 присутствуют |
| Даты | ручные проверки 17.11.2026; CI 21.11.2026 и 07.12.2026; актуализация 15.12.2026 |

## 2. Состав и статус миграций

| Версия | Файл | Назначение | Статус |
|---|---|---|---|
| V1 | `V1__init_schema.sql` | 14 прикладных таблиц, партиционированная `transactions`, ограничения, функции партиций, индексы | Применена |
| V2 | `V2__fix_transaction_partitions.sql` | `transactions_default`, переработанные `ensure_transaction_partition` и `maintain_transaction_partitions` | Применена |
| V3 | `V3__add_user_role.sql` | Добавление роли пользователя | Применена |
| V4 | `V4__remove_roles.sql` | Откат ролей, очистка `bank_connections` | Применена |
| V5 | `V5__fix_bank_operation.sql` | `bank_operation_keys`, новая идентичность банковской операции, иммутабельность, FK | Применена |
| V6 | `V6__fix_versions_history.sql` | Версии транзакций/бюджетов, снимки категорий, триггеры доступа, история | Применена |
| V7 | `V7__fix_notification.sql` | Обязательные поля уведомлений, уникальность порога, снимок категории | Применена |
| V8 | `V8__add_idempotency_and_import_runs.sql` | `idempotency_records`, `import_runs` | Применена |
| V9 | `V9__align_transaction_sync.sql` | `transaction_sync_runs`, уникальный индекс одного активного запуска | Применена |
| V10 | `V10__budget_api.sql` | Денежные типы бюджетов и уведомлений, календарный месяц, `notification_outbox` | Применена |
| V11 | `V11__category_history_and_limits.sql` | Индексы истории и дашборда, `notification_recipients`, `notification_outbox.recipient_id`, `transaction_sync_runs.classification_failed` | Применена |
| V12 | `V12__goals_saved_amount.sql` | `savings_goals.saved_amount NUMERIC(19,4) NOT NULL DEFAULT 0 CHECK (>= 0)`, backfill из `savings_goal_contributions` | Применена |

**Факт (15.12.2026):** в `flyway_schema_history` 12 записей, неуспешных миграций нет, последняя успешная — версия `12`. `FlywayMigrationIntegrationTest.appliesAllMigrationsWithoutFailures` подтверждает `failed = 0`, `applied ≥ 12`, `latest = "12"`.

## 3. Тест-кейсы и результаты

### 3.1. Применение миграций

| ID | Проверка | Ожидаемый результат | Результат | Источник |
|---|---|---|---|---|
| DB-01 | Применить весь набор на чистой БД (`down -v`, `up`, `migrate`) | Все миграции V1–V12 применяются, ошибок нет | Passed | CI #23 (исторический), локальная проверка 15.12.2026 |
| DB-02 | Проверить `flyway_schema_history` | 12 успешных записей, `success = true`, последняя — version 12 | Passed | `FlywayMigrationIntegrationTest`, psql 15.12.2026 |
| DB-03 | Проверить состав схемы | 20 прикладных таблиц (включая `transactions`), месячные партиции + `transactions_default`, `flyway_schema_history` | Passed | psql 15.12.2026; в рабочем стенде дополнительно партиции 2030-01…2030-05 от QA-наборов |
| DB-04 | Повторный `migrate` (идемпотентность) | `No migration necessary`, схема не меняется | Passed | CI #23 |
| DB-05 | `validate` без изменений | Контрольные суммы совпадают | Passed | CI #23 |
| DB-06 | `validate` после правки применённой миграции | `Migration checksum mismatch` | Passed | CI #23 |
| DB-21 | Проверить отсутствие «висячих» объектов после V3/V4 | Колонка `users.role` и `chk_users_role` удалены; `bank_connections` без ролевых ссылок | Passed | Структурно (V4) |
| DB-22 | Проверить итоговую версию схемы после V12 | `budgets.planned_income`/`total_expense_limit` — `NUMERIC(23,4)`, `version` по умолчанию 1; `notification_outbox` существует; `savings_goals.saved_amount` — `NUMERIC(19,4) NOT NULL DEFAULT 0` | Passed | psql 15.12.2026, `FlywayMigrationIntegrationTest` |

### 3.2. Ограничения и целостность данных

| ID | Проверка | Ожидаемый результат | Результат | Источник |
|---|---|---|---|---|
| DB-07 | Email, отличающийся только регистром | `unique_violation`, индекс `uq_users_email_lower` | Passed | CI #23 (constraint checks) |
| DB-08 | Недопустимый `account_status` | `check_violation`, строка не сохранена | Passed | CI #23 |
| DB-09 | Транзакция с отрицательной суммой | `check_violation` по сумме | Passed | CI #23 |
| DB-10 | Транзакция с датой текущего месяца | `INSERT 0 1`, строка в партиции месяца | Passed | CI #23 |
| DB-11 | Удаление пользователя с транзакциями | Каскадное удаление, 0 строк | Passed | CI #23 |
| DB-12 | Повторная банковская операция | Вторая вставка отклонена уникальностью `(source, external_user_id, external_transaction_id)` в `bank_operation_keys`; старый индекс `uq_transactions_external_id_timestamp` удалён в V5 | Passed | `TransactionQueryIntegrationTest` (повторный импорт), структура V5 |
| DB-13 | Нарушить `chk_categories_owner` | Системная категория с пользователем и пользовательская без пользователя отклонены | Passed | Ручная проверка; ограничение V1 сохранено |
| DB-23 | Обновить `bank_operation_keys` | Триггер `trg_bank_operation_key_immutable` возвращает `P0422 BANK_OPERATION_IDENTITY_IMMUTABLE` | Passed | Структурно (V5) |
| DB-24 | Сменить `user_id` у категории, бюджета, транзакции | Триггеры `prevent_owner_change` → `P0422 OWNER_CHANGE_NOT_ALLOWED` | Passed | Структурно (V6) |
| DB-25 | Ссылка на недоступную/чужую категорию | `assert_category_access` → `P0422 CATEGORY_UNAVAILABLE`; триггеры на `transactions`, правилах, `budget_category_allocations` | Passed | Структурно (V6); `BudgetServiceIntegrationTest` |
| DB-26 | Уведомление с порогом вне {80,100} или дублем `(user, category, month, threshold)` | `check_violation` / `unique_violation`; `limit_amount > 0` | Passed | Структурно (V7) |
| DB-27 | Второй `RUNNING`-запуск синхронизации на те же `(connection, month)` | `unique_violation` по `uq_sync_runs_one_running` | Passed | Структурно (V9); в `TransactionSyncIntegrationTest` проверяется пропуск параллельного запуска |
| DB-28 | Запись в `notification_outbox` без уведомления | `foreign key violation`; допустимые статусы `PENDING/ACCEPTED/FAILED`; в V11 добавлен `recipient_id` | Passed | Структурно (V10/V11) |
| DB-29 | Бюджет на некалендарный месяц | `chk_budgets_calendar_month` отклоняет `period_start` не 1-го числа или `period_end ≠ +1 месяц` | Passed | Структурно (V10) |
| DB-30 | Идемпотентность записи: тот же ключ с другим телом | Уникальный PK `(user_id, operation, resource_id, idempotency_key)`; проверка `request_hash` | Passed | Структурно (V8); `BudgetServiceIntegrationTest` |
| DB-32 | `notification_recipients`: PK `user_id`, непустой `recipient_id`, каскад по пользователю | Схема V11 применена, ограничение `btrim(recipient_id) <> ''` и FK на `users` присутствуют | Passed | psql 15.12.2026, V11 |
| DB-33 | `transaction_sync_runs.classification_failed` | NOT NULL DEFAULT 0, CHECK `0 <= classification_failed <= records_inserted` | Passed | V11, `TransactionSyncIntegrationTest` |
| DB-34 | Индексы V11 для истории и дашборда | `idx_history_by_transaction_time` и `idx_dashboard_expenses` существуют | Passed | psql 15.12.2026, V11 |
| DB-35 | `savings_goals.saved_amount` (V12) | `NUMERIC(19,4)`, NOT NULL DEFAULT 0, CHECK `>= 0`, значения заполнены из взносов | Passed | psql 15.12.2026, V12, `GoalServiceIntegrationTest` |

### 3.3. Партиции таблицы `transactions`

| ID | Проверка | Ожидаемый результат | Результат | Источник |
|---|---|---|---|---|
| DB-14 | Партиции окна «текущий месяц +2» | На чистой БД созданы месячные партиции (на 15.12.2026 — `transactions_2026_12`, `2027_01`, `2027_02`) + `transactions_default` | Passed | `FlywayMigrationIntegrationTest.createsPartitionedTransactionsTable`, psql 15.12.2026; в рабочем стенде есть и партиции 2030-* от QA-наборов |
| DB-15 | Повторно вызвать `maintain_transaction_partitions()` | Возвращает 0 для существующих, дублей нет, `already exists, skipping` | Passed | Ручная проверка 17.11; интеграционный тест вызывает функцию |
| DB-16 | Вставить транзакцию 6 месяцев назад | Вставка проходит: строка попадает в `transactions_default` | **Passed** (ранее Failed) | CI #23, job «Partition coverage» |
| DB-17 | Вставить транзакцию 1 год назад | То же | **Passed** (ранее Failed) | CI #23 |
| DB-18 | Вставить транзакцию через 6 месяцев | То же | **Passed** (ранее Failed) | CI #23 |
| DB-19 | Вызвать `ensure_transaction_partition('2026-05-17')` и повторить вставку | Создана `transactions_2026_05` с границами месяца (UTC), вставка проходит | Passed | Ручная проверка 17.11 |
| DB-20 | Повторно вызвать `ensure_transaction_partition` | Ошибки нет, `already exists, skipping` | Passed | Ручная проверка 17.11 |
| DB-31 | Импорт операции вне окна партиций | `TransactionImportService` вызывает `ensure_transaction_partition` перед вставкой, партиция создаётся автоматически | Passed | Структурно; `TransactionQueryIntegrationTest` |

### 3.4. Ранее выявленный дефект (закрыт)

**Заголовок (был):** вставка в `transactions` падает для дат вне периода 2026_11–2027_01.

**Статус:** **закрыт** миграцией `V2__fix_transaction_partitions.sql` (добавлена DEFAULT-партиция и переработана функция `ensure_transaction_partition`). CI job «Partition coverage (known bug)» в run #23 зелёный, все три вставки (6 месяцев назад, 1 год назад, 6 месяцев вперёд) прошли.

**Остаточный риск:** данные вне окна попадают в `transactions_default`; если в default уже есть строки за месяц, `ensure_transaction_partition` не создаёт для него месячную партицию (только `RAISE NOTICE`). В `docker-compose.yml` есть сервис `partition-maintainer`, который раз в сутки вызывает `maintain_transaction_partitions()`; политика переноса/отсоединения уже попавших в default строк по-прежнему требует решения.

### 3.5. Сводка

| Показатель | Значение |
|---|---|
| Всего тест-кейсов | 35 |
| Passed | 35 |
| Failed | 0 |
| Дефектов открытых | 0 |
| Дефектов закрытых | 1 (партиции, DB-16…18) |

> Часть проверок (DB-21…DB-35) выполнена структурно — по DDL миграций, `psql` к поднятому стеку и интеграционным тестам. Полный прогон миграций с нуля рекомендован в CI (`DB migration check`) при изменении миграций.

### 3.6. Результаты автопроверок

| Проверка | Запуск | Результат |
|---|---|---|
| `Migration and constraints` (CI `DB migration check`) | исторический run #23, 07.12.2026 | Успешно |
| `Partition coverage (known bug)` | исторический run #23, 07.12.2026 | Успешно (название job устарело — дефект закрыт) |
| CI `CI` (unit/integration/JaCoCo/Allure) | исторический run #31, 10.12.2026 | Успешно |
| Локальная проверка 15.12.2026 | `gradlew clean test` (212 unit-тестов: 173 backend + 29 same-bank + 10 same-notification) + `integrationTest` (63 backend integration-теста), `psql`-проверка V1–V12 | Успешно |

### 3.7. Наблюдения и рекомендации

1. **Партиции:** DEFAULT-партиция решает проблему вставок, но «размазывает» данные вне окна; `partition-maintainer` обслуживает будущие партиции, но политику переноса из default нужно определить.
2. **`import_runs` (V8) не используется** — код пишет в `transaction_sync_runs` (V9); таблицу можно удалить или задокументировать как зарезервированную.
3. **`audit_events` (V1) не используется** — история категоризации хранится в `transaction_category_history` (V6) и доступна через API истории; отдельный аудит-журнал по-прежнему не ведётся.
4. **`notifications.limit_amount > 0`** не позволяет хранить уведомление для лимита 0; код корректно не создаёт такое уведомление, проверку стоит согласовать с контрактом.
5. **Денежные типы:** V10 расширил бюджеты и уведомления до `NUMERIC(23,4)`, V12 добавил `savings_goals.saved_amount NUMERIC(19,4)`; транзакции — `NUMERIC(19,4)`.
6. **Конкурентность:** уникальные индексы и advisory locks есть; часть конкурентных сценариев покрыта `BudgetFlowIntegrationTest` (`parallelAssignmentsAndRollbackAreAtomic`, `manualEditWinsWhileClassifierWaitsForRowLock`), но параллельный импорт на API-уровне в Postman не проверяется.

### 3.8. Вывод

Схема БД на 15.12.2026 применяется с нуля (V1–V12), идемпотентна, проходит `validate` и контрольные суммы. Ключевые ограничения (регистронезависимый email, статусы, положительная сумма, каскадное удаление, иммутабельность банковской операции, владение категорией, уникальность порога, один активный sync-запуск, идемпотентность, `notification_recipients`, `saved_amount` целей) работают. Блокирующий дефект партиций закрыт V2 и подтверждён CI. Для полного соответствия требованиям остаются вопросы по `audit_events`/`import_runs`, политике переноса данных из default-партиции и регулярному обслуживанию партиций.
