# Отчёт о тестировании БД (Flyway V1–V13)

> **Актуализировано:** 22.12.2026, ветка `feature/registration-test`. Имя файла сохранено для истории; отчёт охватывает актуальный набор миграций. Новых миграций в рамках аудита регистрации не добавлялось.

## Состав миграций

| Версия | Файл | Ключевое назначение |
|---|---|---|
| V1 | `V1__init_schema.sql` | базовая схема, партиционированная `transactions`, ограничения, функции обслуживания партиций |
| V2 | `V2__fix_transaction_partitions.sql` | `transactions_default`, `ensure_transaction_partition`, `maintain_transaction_partitions` |
| V3 | `V3__add_user_role.sql` | добавление роли |
| V4 | `V4__remove_roles.sql` | откат ролей и очистка |
| V5 | `V5__fix_bank_operation.sql` | `bank_operation_keys`, идентичность/иммутабельность банковской операции |
| V6 | `V6__fix_versions_history.sql` | optimistic versioning, `change_transaction_category`, история и снимки |
| V7 | `V7__fix_notification.sql` | уведомления, outbox, уникальность порога, limit > 0 |
| V8 | `V8__add_idempotency_and_import_runs.sql` | `idempotency_records`, `import_runs`, ключи повторов |
| V9 | `V9__align_transaction_sync.sql` | `transaction_sync_runs`, уникальный running-запуск |
| V10 | `V10__budget_api.sql` | версии бюджета, распределения, API-представление |
| V11 | `V11__category_history_and_limits.sql` | индексы истории/дашборда, `notification_recipients`, `recipient_id`, `classification_failed` |
| V12 | `V12__goals_saved_amount.sql` | `savings_goals.saved_amount` и backfill из взносов |
| V13 | `V13__align_import_statuses.sql` | статусы sync `COMPLETE/PARTIAL/FAILED`, счётчики и CHECK-ограничения |

## Проверка

| Проверка | Результат |
|---|---|
| PostgreSQL | `postgres:16-alpine` в Testcontainers и Docker Compose |
| Flyway | V1–V13 применяются с нуля; checksum/validate успешны; `FlywayMigrationIntegrationTest` — PASS |
| Схема/ограничения | уникальность idempotency-ключа, один RUNNING sync на connection+month, CHECK статусов/счётчиков sync, limit_amount > 0, immutable bank identity, FK/ownership, partitions + default |
| Регистрация в БД | существующий уникальный индекс `uq_users_email_lower` обеспечивает атомарность `INSERT ... ON CONFLICT (LOWER(email)) DO NOTHING RETURNING id`; конкурентные HTTP-регистрации создают одного пользователя; ошибка вставки стартовых категорий (DB-триггер) откатывает пользователя; повторный вызов категорий не создаёт дублей — PASS |
| Реальные SQL-сценарии | `TransactionQueryIntegrationTest`, `BudgetFlowIntegrationTest`, `GoalServiceIntegrationTest`, `GoalServiceRaceIntegrationTest`, `TransactionSyncIntegrationTest`, `HistoryRepositoryIntegrationTest`, `NotificationRepositoryIntegrationTest`, `AuthRateLimitIntegrationTest`, `AuthenticationApiIntegrationTest`, `UserRepositoryIntegrationTest` — PASS |
| Testcontainers | реальный PostgreSQL, без подмены репозиториев моками; тег `integration`, задача `integrationTest` |
| Compose | `docker compose config --quiet` — PASS; стек `postgres/same-bank/same-notification/backend` healthy; workflow проверяет `flyway_schema_history` |
