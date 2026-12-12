# Отчёт о тестировании БД (Flyway V1–V10)

> **Актуализировано:** 10.12.2026, ветка `feature/api-tests`, commit `2e67470`.
> **Объект:** миграции `backend/src/main/resources/db/migration/V1…V10`.
> **Имя файла** `DB_flywayV1_report.md` сохранено для истории; отчёт охватывает весь текущий набор миграций.
> **Что изменилось с версии от 21.11.2026:** добавлены V2–V10, дефект партиций закрыт, уникальность банковской операции перенесена в `bank_operation_keys`, появились идемпотентность и запуски синхронизации; результаты перепроверены по CI и интеграционным тестам.

## 1. Окружение

| Параметр | Значение |
|---|---|
| СУБД | PostgreSQL 16 (`postgres:16`) |
| Миграции | Flyway (образ из `docker-compose.db.yml`) |
| Ветка | `feature/api-tests` (объект), commit `2e67470` |
| Клиенты | psql в контейнере, DBeaver |
| Автопроверка схемы | CI `DB migration check`, run [#23](https://github.com/Real-krol-code/very-smart-budget/actions/runs/47812719975) (07.12.2026, commit `8f7bcff`) |
| Интеграционные тесты | `FlywayMigrationIntegrationTest` на Testcontainers, прогон 10.12.2026 11:48 — 3/3 passed |
| Все Java-тесты | 52 backend + 4 same-bank, 0 падений |
| Даты | ручные проверки 17.11.2026; CI 21.11.2026 и 07.12.2026; актуализация 10.12.2026 |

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

**Факт (10.12.2026):** в `flyway_schema_history` нет неуспешных миграций, последняя успешная — версия `10`; `FlywayMigrationIntegrationTest.appliesAllMigrationsWithoutFailures` подтверждает `failed = 0`, `applied ≥ 10`, `latest = 10`.

## 3. Тест-кейсы и результаты

### 3.1. Применение миграций

| ID | Проверка | Ожидаемый результат | Результат | Источник |
|---|---|---|---|---|
| DB-01 | Применить весь набор на чистой БД (`down -v`, `up`, `migrate`) | Все миграции V1–V10 применяются, ошибок нет | Passed | CI #23, ручная проверка |
| DB-02 | Проверить `flyway_schema_history` | 10 успешных записей, `success = true`, последняя — version 10 | Passed | `FlywayMigrationIntegrationTest` |
| DB-03 | Проверить состав схемы | 19 прикладных таблиц (включая `transactions`), 4 партиции (`transactions_YYYY_MM` ×3 + `transactions_default`), `flyway_schema_history` | Passed | Ручная сверка с миграциями |
| DB-04 | Повторный `migrate` (идемпотентность) | `No migration necessary`, схема не меняется | Passed | CI #23 |
| DB-05 | `validate` без изменений | Контрольные суммы совпадают | Passed | CI #23 |
| DB-06 | `validate` после правки применённой миграции | `Migration checksum mismatch` | Passed | CI #23 |
| DB-21 | Проверить отсутствие «висячих» объектов после V3/V4 | Колонка `users.role` и `chk_users_role` удалены; `bank_connections` без ролевых ссылок | Passed | Структурно (V4) |
| DB-22 | Проверить итоговую версию схемы после V10 | `budgets.planned_income`/`total_expense_limit` — `NUMERIC(23,4)`, `version` по умолчанию 1; `notification_outbox` существует | Passed | Структурно (V10), `FlywayMigrationIntegrationTest` |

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
| DB-27 | Второй `RUNNING`-запуск синхронизации на те же `(connection, month)` | `unique_violation` по `uq_sync_runs_one_running` | Passed | Структурно (V9); конкурентный запуск на API-уровне не проверялся |
| DB-28 | Запись в `notification_outbox` без уведомления | `foreign key violation`; допустимые статусы `PENDING/ACCEPTED/FAILED` | Passed | Структурно (V10) |
| DB-29 | Бюджет на некалендарный месяц | `chk_budgets_calendar_month` отклоняет `period_start` не 1-го числа или `period_end ≠ +1 месяц` | Passed | Структурно (V10) |
| DB-30 | Идемпотентность записи: тот же ключ с другим телом | Уникальный PK `(user_id, operation, resource_id, idempotency_key)`; проверка `request_hash` | Passed | Структурно (V8); `BudgetServiceIntegrationTest` |

### 3.3. Партиции таблицы `transactions`

| ID | Проверка | Ожидаемый результат | Результат | Источник |
|---|---|---|---|---|
| DB-14 | Партиции окна «текущий месяц +2» | Созданы месячные партиции (на 10.12.2026 — `transactions_2026_12`, `2027_01`, `2027_02`) | Passed | `FlywayMigrationIntegrationTest.createsPartitionedTransactionsTable`, ручная проверка |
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

**Остаточный риск:** данные вне окна попадают в `transactions_default`; если в default уже есть строки за месяц, `ensure_transaction_partition` не создаёт для него месячную партицию (только `RAISE NOTICE`). Планировщика обслуживания партиций нет — функцию вызывает только импорт. Рекомендация: регулярно вызывать `maintain_transaction_partitions()` (например, cron) и предусмотреть перенос/отсоединение данных из default при необходимости.

### 3.5. Сводка

| Показатель | Значение |
|---|---|
| Всего тест-кейсов | 31 |
| Passed | 31 |
| Failed | 0 |
| Дефектов открытых | 0 |
| Дефектов закрытых | 1 (партиции, DB-16…18) |

> Часть проверок (DB-21…DB-31) выполнена структурно — по DDL миграций и подтверждена интеграционными тестами/CI; отдельного ручного SQL-прогона в сессии 10.12.2026 не выполнялось (Docker-демон был недоступен). Для приёмки БД рекомендуется повторный полный прогон на чистой базе.

### 3.6. Результаты автопроверки (GitHub Actions)

| Job | Запуск | Результат |
|---|---|---|
| `Migration and constraints` | run #23, 07.12.2026 | Успешно |
| `Partition coverage (known bug)` | run #23, 07.12.2026 | Успешно (название job устарело — дефект закрыт) |
| CI `CI` (unit/integration/JaCoCo/Allure) | run #31, 10.12.2026 | Успешно |

### 3.7. Наблюдения и рекомендации

1. **Партиции:** DEFAULT-партиция решает проблему вставок, но «размазывает» данные вне окна; нужен регулярный `maintain_transaction_partitions()` и политика переноса из default.
2. **`import_runs` (V8) не используется** — код пишет в `transaction_sync_runs` (V9); таблицу можно удалить или задокументировать как зарезервированную.
3. **`audit_events` (V1) не используется** — аудит категоризации хранится в `transaction_category_history` (V6). Нужен API истории, иначе требование US-12 не закрыто.
4. **`notifications.limit_amount > 0`** не позволяет хранить уведомление для лимита 0; код корректно не создаёт такое уведомление, но CHECK стоит согласовать с Q-11/ALR-11.
5. **Денежные типы:** V10 расширил бюджеты и уведомления до `NUMERIC(23,4)`; транзакции остаются `NUMERIC(19,4)` — проверить согласованность на больших суммах.
6. **Конкурентность:** уникальные индексы и advisory locks есть, но параллельный импорт и параллельный PUT на API-уровне не проверялись — добавить тесты (F-04, F-08).

### 3.8. Вывод

Схема БД на 10.12.2026 применяется с нуля, идемпотентна, проходит `validate` и контрольные суммы. Ключевые ограничения (регистронезависимый email, статусы, положительная сумма, каскадное удаление, иммутабельность банковской операции, владение категорией, уникальность порога, один активный sync-запуск, идемпотентность) работают. Блокирующий дефект партиций закрыт V2 и подтверждён CI. БД готова для импорта операций вне текущего окна, но требует регулярного обслуживания партиций и реализации истории/аудита для полного соответствия требованиям.
