# Postman E2E (newman) — PASS

> **Отчёт о системном прогоне Postman-коллекций.**
>
> **Окружение:** `Finance App — local` · **baseUrl:** `http://localhost:8080` · **Same Bank:** `http://localhost:8081`
> **Ветка:** `feature/api-tests` · **commit:** `b433e29` · **connectionId:** `48e36ff8-60a4-4309-a930-bc89f7ae8176`
> **Сгенерировано:** 09.12.2026 16:51:43 UTC

## Сводка

| Показатель | Значение |
|---|---:|
| Коллекций | 17 |
| Запросов | 66 |
| Упавших запросов | 0 |
| Проверок (assertions) | 94 |
| Упавших проверок | 0 |
| Ошибок запросов/скриптов | 0 |
| Длительность | 15.5 с |

## Коллекции

| № | Коллекция | Запросы | Проверки | Статус | Время |
|---:|---|---:|---:|---|---:|
| 00 | Health check (Backend + Same Bank) | 2 / 0 | 2 / 0 | ✅ PASS | 824 мс |
| 01 | POST /v1/auth/login | 4 / 0 | 7 / 0 | ✅ PASS | 1.5 с |
| 02 | GET /v1/auth/me | 4 / 0 | 5 / 0 | ✅ PASS | 836 мс |
| 03 | GET /v1/categories | 4 / 0 | 6 / 0 | ✅ PASS | 835 мс |
| 04 | POST /v1/goals | 4 / 0 | 5 / 0 | ✅ PASS | 851 мс |
| 05 | GET /v1/goals | 4 / 0 | 7 / 0 | ✅ PASS | 838 мс |
| 06 | GET /v1/goals/{goalId} | 4 / 0 | 5 / 0 | ✅ PASS | 790 мс |
| 07 | POST /v1/goals/{goalId}/contributions | 4 / 0 | 6 / 0 | ✅ PASS | 838 мс |
| 08 | POST /v1/sync/bank-connections/{connectionId} | 4 / 0 | 7 / 0 | ✅ PASS | 1.4 с |
| 09 | GET /v1/transactions | 4 / 0 | 7 / 0 | ✅ PASS | 838 мс |
| 10 | GET /v1/transactions/{transactionId} | 4 / 0 | 5 / 0 | ✅ PASS | 818 мс |
| 11 | PUT /v1/transactions/{transactionId}/category | 4 / 0 | 5 / 0 | ✅ PASS | 865 мс |
| 12 | POST /v1/budgets | 4 / 0 | 6 / 0 | ✅ PASS | 867 мс |
| 13 | GET /v1/budgets/{budgetId} | 4 / 0 | 5 / 0 | ✅ PASS | 821 мс |
| 14 | PUT /v1/budgets/{budgetId} | 4 / 0 | 5 / 0 | ✅ PASS | 839 мс |
| 15 | GET Same Bank /v1/users/{externalUserId}/transactions | 4 / 0 | 6 / 0 | ✅ PASS | 870 мс |
| 16 | POST Same Bank /test/users/{externalUserId}/transactions | 4 / 0 | 5 / 0 | ✅ PASS | 899 мс |

_Формат «запросы» и «проверки»: всего / упало._

## Детали по коллекциям

### 00 — Health check (Backend + Same Bank) — ✅ PASS

Запросов: 2 · Проверок: 2 · упало проверок: 0 · 824 мс

| # | Запрос | Метод | Endpoint | Код | Время | Проверки |
|---:|---|---|---|---|---:|---|
| 1 | 01 — Backend health | `GET` | `http://localhost:8080/actuator/health` | 200 OK | 28 мс | 1/1 ✓ |
| 2 | 02 — Same Bank health | `GET` | `http://localhost:8081/actuator/health` | 200 OK | 6 мс | 1/1 ✓ |

### 01 — POST /v1/auth/login — ✅ PASS

Запросов: 4 · Проверок: 7 · упало проверок: 0 · 1.5 с

| # | Запрос | Метод | Endpoint | Код | Время | Проверки |
|---:|---|---|---|---|---:|---|
| 1 | 01 — Успешный вход | `POST` | `http://localhost:8080/v1/auth/login` | 200 OK | 262 мс | 3/3 ✓ |
| 2 | 02 — Неверный пароль | `POST` | `http://localhost:8080/v1/auth/login` | 401 Unauthorized | 215 мс | 1/1 ✓ |
| 3 | 03 — Пустой login | `POST` | `http://localhost:8080/v1/auth/login` | 400 Bad Request | 7 мс | 1/1 ✓ |
| 4 | 04 — Login в верхнем регистре | `POST` | `http://localhost:8080/v1/auth/login` | 200 OK | 213 мс | 2/2 ✓ |

### 02 — GET /v1/auth/me — ✅ PASS

Запросов: 4 · Проверок: 5 · упало проверок: 0 · 836 мс

| # | Запрос | Метод | Endpoint | Код | Время | Проверки |
|---:|---|---|---|---|---:|---|
| 1 | 01 — Текущий пользователь | `GET` | `http://localhost:8080/v1/auth/me` | 200 OK | 33 мс | 2/2 ✓ |
| 2 | 02 — Без токена | `GET` | `http://localhost:8080/v1/auth/me` | 401 Unauthorized | 6 мс | 1/1 ✓ |
| 3 | 03 — Поддельный JWT | `GET` | `http://localhost:8080/v1/auth/me` | 401 Unauthorized | 5 мс | 1/1 ✓ |
| 4 | 04 — Basic вместо Bearer | `GET` | `http://localhost:8080/v1/auth/me` | 401 Unauthorized | 4 мс | 1/1 ✓ |

### 03 — GET /v1/categories — ✅ PASS

Запросов: 4 · Проверок: 6 · упало проверок: 0 · 835 мс

| # | Запрос | Метод | Endpoint | Код | Время | Проверки |
|---:|---|---|---|---|---:|---|
| 1 | 01 — Список категорий | `GET` | `http://localhost:8080/v1/categories` | 200 OK | 29 мс | 2/2 ✓ |
| 2 | 02 — Без токена | `GET` | `http://localhost:8080/v1/categories` | 401 Unauthorized | 4 мс | 1/1 ✓ |
| 3 | 03 — Некорректный JWT | `GET` | `http://localhost:8080/v1/categories` | 401 Unauthorized | 4 мс | 1/1 ✓ |
| 4 | 04 — Bearer в нижнем регистре | `GET` | `http://localhost:8080/v1/categories` | 200 OK | 5 мс | 2/2 ✓ |

### 04 — POST /v1/goals — ✅ PASS

Запросов: 4 · Проверок: 5 · упало проверок: 0 · 851 мс

| # | Запрос | Метод | Endpoint | Код | Время | Проверки |
|---:|---|---|---|---|---:|---|
| 1 | 01 — Создать цель | `POST` | `http://localhost:8080/v1/goals` | 201 Created | 39 мс | 2/2 ✓ |
| 2 | 02 — Нулевая сумма | `POST` | `http://localhost:8080/v1/goals` | 400 Bad Request | 9 мс | 1/1 ✓ |
| 3 | 03 — Некорректная валюта | `POST` | `http://localhost:8080/v1/goals` | 400 Bad Request | 8 мс | 1/1 ✓ |
| 4 | 04 — Прошедшая targetDate | `POST` | `http://localhost:8080/v1/goals` | 400 Bad Request | 7 мс | 1/1 ✓ |

### 05 — GET /v1/goals — ✅ PASS

Запросов: 4 · Проверок: 7 · упало проверок: 0 · 838 мс

| # | Запрос | Метод | Endpoint | Код | Время | Проверки |
|---:|---|---|---|---|---:|---|
| 1 | 01 — Список целей | `GET` | `http://localhost:8080/v1/goals?limit=50` | 200 OK | 27 мс | 3/3 ✓ |
| 2 | 02 — Фильтр активных целей | `GET` | `http://localhost:8080/v1/goals?status=ACTIVE&limit=50` | 200 OK | 7 мс | 2/2 ✓ |
| 3 | 03 — Неизвестный статус | `GET` | `http://localhost:8080/v1/goals?status=UNKNOWN` | 400 Bad Request | 9 мс | 1/1 ✓ |
| 4 | 04 — Некорректный cursor | `GET` | `http://localhost:8080/v1/goals?cursor=not-a-valid-cursor` | 400 Bad Request | 7 мс | 1/1 ✓ |

### 06 — GET /v1/goals/{goalId} — ✅ PASS

Запросов: 4 · Проверок: 5 · упало проверок: 0 · 790 мс

| # | Запрос | Метод | Endpoint | Код | Время | Проверки |
|---:|---|---|---|---|---:|---|
| 1 | 01 — Получить созданную цель | `GET` | `http://localhost:8080/v1/goals/0a2b83c7-cb2f-475d-ab9d-221fc1f81da5` | 200 OK | 25 мс | 2/2 ✓ |
| 2 | 02 — Несуществующая цель | `GET` | `http://localhost:8080/v1/goals/00000000-0000-4000-8000-000000000001` | 404 Not Found | 6 мс | 1/1 ✓ |
| 3 | 03 — Некорректный UUID | `GET` | `http://localhost:8080/v1/goals/not-a-uuid` | 400 Bad Request | 13 мс | 1/1 ✓ |
| 4 | 04 — Без токена | `GET` | `http://localhost:8080/v1/goals/0a2b83c7-cb2f-475d-ab9d-221fc1f81da5` | 401 Unauthorized | 5 мс | 1/1 ✓ |

### 07 — POST /v1/goals/{goalId}/contributions — ✅ PASS

Запросов: 4 · Проверок: 6 · упало проверок: 0 · 838 мс

| # | Запрос | Метод | Endpoint | Код | Время | Проверки |
|---:|---|---|---|---|---:|---|
| 1 | 01 — Малое пополнение | `POST` | `http://localhost:8080/v1/goals/0a2b83c7-cb2f-475d-ab9d-221fc1f81da5/contributions` | 201 Created | 29 мс | 2/2 ✓ |
| 2 | 02 — Некорректная сумма | `POST` | `http://localhost:8080/v1/goals/0a2b83c7-cb2f-475d-ab9d-221fc1f81da5/contributions` | 400 Bad Request | 7 мс | 1/1 ✓ |
| 3 | 03 — Довести цель до выполнения | `POST` | `http://localhost:8080/v1/goals/0a2b83c7-cb2f-475d-ab9d-221fc1f81da5/contributions` | 201 Created | 11 мс | 2/2 ✓ |
| 4 | 04 — Пополнение завершённой цели | `POST` | `http://localhost:8080/v1/goals/0a2b83c7-cb2f-475d-ab9d-221fc1f81da5/contributions` | 409 Conflict | 7 мс | 1/1 ✓ |

### 08 — POST /v1/sync/bank-connections/{connectionId} — ✅ PASS

Запросов: 4 · Проверок: 7 · упало проверок: 0 · 1.4 с

| # | Запрос | Метод | Endpoint | Код | Время | Проверки |
|---:|---|---|---|---|---:|---|
| 1 | 01 — Запустить синхронизацию | `POST` | `http://localhost:8080/v1/sync/bank-connections/48e36ff8-60a4-4309-a930-bc89f7ae8176?month=2026-12` | 200 OK | 292 мс | 2/2 ✓ |
| 2 | 02 — Неверный формат месяца | `POST` | `http://localhost:8080/v1/sync/bank-connections/48e36ff8-60a4-4309-a930-bc89f7ae8176?month=2026-99` | 400 Bad Request | 10 мс | 1/1 ✓ |
| 3 | 03 — Подключение не найдено | `POST` | `http://localhost:8080/v1/sync/bank-connections/00000000-0000-4000-8000-000000000005?month=2026-12` | 404 Not Found | 9 мс | 1/1 ✓ |
| 4 | 04 — Повторная синхронизация | `POST` | `http://localhost:8080/v1/sync/bank-connections/48e36ff8-60a4-4309-a930-bc89f7ae8176?month=2026-12` | 200 OK | 222 мс | 3/3 ✓ |

### 09 — GET /v1/transactions — ✅ PASS

Запросов: 4 · Проверок: 7 · упало проверок: 0 · 838 мс

| # | Запрос | Метод | Endpoint | Код | Время | Проверки |
|---:|---|---|---|---|---:|---|
| 1 | 01 — Транзакции за месяц | `GET` | `http://localhost:8080/v1/transactions?month=2026-12&limit=10` | 200 OK | 25 мс | 3/3 ✓ |
| 2 | 02 — Только расходы | `GET` | `http://localhost:8080/v1/transactions?month=2026-12&limit=50&type=EXPENSE` | 200 OK | 12 мс | 2/2 ✓ |
| 3 | 03 — Неизвестный тип | `GET` | `http://localhost:8080/v1/transactions?month=2026-12&type=REFUND` | 400 Bad Request | 7 мс | 1/1 ✓ |
| 4 | 04 — Некорректный cursor | `GET` | `http://localhost:8080/v1/transactions?month=2026-12&cursor=bad-cursor` | 400 Bad Request | 8 мс | 1/1 ✓ |

### 10 — GET /v1/transactions/{transactionId} — ✅ PASS

Запросов: 4 · Проверок: 5 · упало проверок: 0 · 818 мс

| # | Запрос | Метод | Endpoint | Код | Время | Проверки |
|---:|---|---|---|---|---:|---|
| 1 | 01 — Получить транзакцию | `GET` | `http://localhost:8080/v1/transactions/55390b39-8b63-41ca-8d6d-f802971b458b` | 200 OK | 29 мс | 2/2 ✓ |
| 2 | 02 — Несуществующий UUID | `GET` | `http://localhost:8080/v1/transactions/00000000-0000-4000-8000-000000000002` | 404 Not Found | 8 мс | 1/1 ✓ |
| 3 | 03 — Некорректный UUID | `GET` | `http://localhost:8080/v1/transactions/not-a-uuid` | 400 Bad Request | 6 мс | 1/1 ✓ |
| 4 | 04 — Без токена | `GET` | `http://localhost:8080/v1/transactions/55390b39-8b63-41ca-8d6d-f802971b458b` | 401 Unauthorized | 6 мс | 1/1 ✓ |

### 11 — PUT /v1/transactions/{transactionId}/category — ✅ PASS

Запросов: 4 · Проверок: 5 · упало проверок: 0 · 865 мс

| # | Запрос | Метод | Endpoint | Код | Время | Проверки |
|---:|---|---|---|---|---:|---|
| 1 | 01 — Изменить категорию | `PUT` | `http://localhost:8080/v1/transactions/55390b39-8b63-41ca-8d6d-f802971b458b/category` | 200 OK | 30 мс | 2/2 ✓ |
| 2 | 02 — Старая версия | `PUT` | `http://localhost:8080/v1/transactions/55390b39-8b63-41ca-8d6d-f802971b458b/category` | 409 Conflict | 8 мс | 1/1 ✓ |
| 3 | 03 — Отрицательная версия | `PUT` | `http://localhost:8080/v1/transactions/55390b39-8b63-41ca-8d6d-f802971b458b/category` | 400 Bad Request | 6 мс | 1/1 ✓ |
| 4 | 04 — Транзакция не найдена | `PUT` | `http://localhost:8080/v1/transactions/00000000-0000-4000-8000-000000000003/category` | 404 Not Found | 10 мс | 1/1 ✓ |

### 12 — POST /v1/budgets — ✅ PASS

Запросов: 4 · Проверок: 6 · упало проверок: 0 · 867 мс

| # | Запрос | Метод | Endpoint | Код | Время | Проверки |
|---:|---|---|---|---|---:|---|
| 1 | 01 — Создать бюджет | `POST` | `http://localhost:8080/v1/budgets` | 201 Created | 33 мс | 2/2 ✓ |
| 2 | 02 — Идемпотентный повтор | `POST` | `http://localhost:8080/v1/budgets` | 201 Created | 7 мс | 2/2 ✓ |
| 3 | 03 — Ключ с изменённым payload | `POST` | `http://localhost:8080/v1/budgets` | 409 Conflict | 7 мс | 1/1 ✓ |
| 4 | 04 — Без Idempotency-Key | `POST` | `http://localhost:8080/v1/budgets` | 400 Bad Request | 5 мс | 1/1 ✓ |

### 13 — GET /v1/budgets/{budgetId} — ✅ PASS

Запросов: 4 · Проверок: 5 · упало проверок: 0 · 821 мс

| # | Запрос | Метод | Endpoint | Код | Время | Проверки |
|---:|---|---|---|---|---:|---|
| 1 | 01 — Получить бюджет | `GET` | `http://localhost:8080/v1/budgets/cdbdc342-0a47-423d-ae28-d11abb79ea09` | 200 OK | 25 мс | 2/2 ✓ |
| 2 | 02 — Бюджет не найден | `GET` | `http://localhost:8080/v1/budgets/00000000-0000-4000-8000-000000000004` | 404 Not Found | 7 мс | 1/1 ✓ |
| 3 | 03 — Некорректный UUID | `GET` | `http://localhost:8080/v1/budgets/not-a-uuid` | 400 Bad Request | 6 мс | 1/1 ✓ |
| 4 | 04 — Без токена | `GET` | `http://localhost:8080/v1/budgets/cdbdc342-0a47-423d-ae28-d11abb79ea09` | 401 Unauthorized | 5 мс | 1/1 ✓ |

### 14 — PUT /v1/budgets/{budgetId} — ✅ PASS

Запросов: 4 · Проверок: 5 · упало проверок: 0 · 839 мс

| # | Запрос | Метод | Endpoint | Код | Время | Проверки |
|---:|---|---|---|---|---:|---|
| 1 | 01 — Обновить бюджет | `PUT` | `http://localhost:8080/v1/budgets/cdbdc342-0a47-423d-ae28-d11abb79ea09` | 200 OK | 27 мс | 2/2 ✓ |
| 2 | 02 — Конфликт версии | `PUT` | `http://localhost:8080/v1/budgets/cdbdc342-0a47-423d-ae28-d11abb79ea09` | 409 Conflict | 7 мс | 1/1 ✓ |
| 3 | 03 — Некорректная сумма allocations | `PUT` | `http://localhost:8080/v1/budgets/cdbdc342-0a47-423d-ae28-d11abb79ea09` | 422 Unprocessable Entity (WebDAV) (RFC 4918) | 6 мс | 1/1 ✓ |
| 4 | 04 — Нулевая версия | `PUT` | `http://localhost:8080/v1/budgets/cdbdc342-0a47-423d-ae28-d11abb79ea09` | 400 Bad Request | 5 мс | 1/1 ✓ |

### 15 — GET Same Bank /v1/users/{externalUserId}/transactions — ✅ PASS

Запросов: 4 · Проверок: 6 · упало проверок: 0 · 870 мс

| # | Запрос | Метод | Endpoint | Код | Время | Проверки |
|---:|---|---|---|---|---:|---|
| 1 | 01 — Первая страница | `GET` | `http://localhost:8081/v1/users/ext-user-1/transactions?month=2026-12&limit=10` | 200 OK | 20 мс | 2/2 ✓ |
| 2 | 02 — Следующая страница | `GET` | `http://localhost:8081/v1/users/ext-user-1/transactions?month=2026-12&limit=10&cursor=MjAyNi0xMi0wMlQyMTowMFp8dHhuLTAwOQ` | 200 OK | 5 мс | 2/2 ✓ |
| 3 | 03 — Некорректный month | `GET` | `http://localhost:8081/v1/users/ext-user-1/transactions?month=2026-99` | 400 Bad Request | 13 мс | 1/1 ✓ |
| 4 | 04 — Без service token | `GET` | `http://localhost:8081/v1/users/ext-user-1/transactions?month=2026-12` | 401 Unauthorized | 5 мс | 1/1 ✓ |

### 16 — POST Same Bank /test/users/{externalUserId}/transactions — ✅ PASS

Запросов: 4 · Проверок: 5 · упало проверок: 0 · 899 мс

| # | Запрос | Метод | Endpoint | Код | Время | Проверки |
|---:|---|---|---|---|---:|---|
| 1 | 01 — Добавить операцию | `POST` | `http://localhost:8081/test/users/ext-user-1/transactions` | 200 OK | 24 мс | 1/1 ✓ |
| 2 | 02 — Повторная отправка того же payload | `POST` | `http://localhost:8081/test/users/ext-user-1/transactions` | 200 OK | 4 мс | 1/1 ✓ |
| 3 | 03 — Upsert с тем же id и другой суммой | `GET` | `http://localhost:8081/v1/users/ext-user-1/transactions?month=2026-12&limit=200` | 200 OK | 4 мс | 2/2 ✓ |
| 4 | 04 — Без service token | `POST` | `http://localhost:8081/test/users/ext-user-1/transactions` | 401 Unauthorized | 3 мс | 1/1 ✓ |

## Артефакты прогона

| Файл | Назначение |
|---|---|
| `report.html` | Подробный HTML-отчёт (интерактивный) |
| `report.md` | Этот файл — Markdown-отчёт |
| `summary.md` | Короткая сводка для CI |
| `junit.xml` | JUnit для CI |
| `raw/*.json` | Сырые экспорты newman |
| `manifest.json` | Метаданные прогона |

---

_Пересборка: `node postman/scripts/qa-run.mjs report --out <каталог>`._

