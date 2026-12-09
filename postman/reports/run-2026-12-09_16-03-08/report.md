# Postman E2E (newman) — PASS

> **Отчёт о системном прогоне Postman-коллекций.**
>
> **Окружение:** `Finance App — local` · **baseUrl:** `http://localhost:8080` · **Same Bank:** `http://localhost:8081`
> **Ветка:** `—` · **commit:** `—` · **connectionId:** `cec7646b-32e1-4f41-8cb1-d0e54b69686f`
> **Сгенерировано:** 09.12.2026 16:09:58 UTC

## Сводка

| Показатель | Значение |
|---|---:|
| Коллекций | 17 |
| Запросов | 66 |
| Упавших запросов | 0 |
| Проверок (assertions) | 94 |
| Упавших проверок | 0 |
| Ошибок запросов/скриптов | 0 |
| Длительность | 15.6 с |

## Коллекции

| № | Коллекция | Запросы | Проверки | Статус | Время |
|---:|---|---:|---:|---|---:|
| 00 | Health check (Backend + Same Bank) | 2 / 0 | 2 / 0 | ✅ PASS | 645 мс |
| 01 | POST /v1/auth/login | 4 / 0 | 7 / 0 | ✅ PASS | 1.4 с |
| 02 | GET /v1/auth/me | 4 / 0 | 5 / 0 | ✅ PASS | 820 мс |
| 03 | GET /v1/categories | 4 / 0 | 6 / 0 | ✅ PASS | 821 мс |
| 04 | POST /v1/goals | 4 / 0 | 5 / 0 | ✅ PASS | 837 мс |
| 05 | GET /v1/goals | 4 / 0 | 7 / 0 | ✅ PASS | 822 мс |
| 06 | GET /v1/goals/{goalId} | 4 / 0 | 5 / 0 | ✅ PASS | 837 мс |
| 07 | POST /v1/goals/{goalId}/contributions | 4 / 0 | 6 / 0 | ✅ PASS | 837 мс |
| 08 | POST /v1/sync/bank-connections/{connectionId} | 4 / 0 | 7 / 0 | ✅ PASS | 1.6 с |
| 09 | GET /v1/transactions | 4 / 0 | 7 / 0 | ✅ PASS | 869 мс |
| 10 | GET /v1/transactions/{transactionId} | 4 / 0 | 5 / 0 | ✅ PASS | 834 мс |
| 11 | PUT /v1/transactions/{transactionId}/category | 4 / 0 | 5 / 0 | ✅ PASS | 867 мс |
| 12 | POST /v1/budgets | 4 / 0 | 6 / 0 | ✅ PASS | 867 мс |
| 13 | GET /v1/budgets/{budgetId} | 4 / 0 | 5 / 0 | ✅ PASS | 835 мс |
| 14 | PUT /v1/budgets/{budgetId} | 4 / 0 | 5 / 0 | ✅ PASS | 852 мс |
| 15 | GET Same Bank /v1/users/{externalUserId}/transactions | 4 / 0 | 6 / 0 | ✅ PASS | 838 мс |
| 16 | POST Same Bank /test/users/{externalUserId}/transactions | 4 / 0 | 5 / 0 | ✅ PASS | 900 мс |

_Формат «запросы» и «проверки»: всего / упало._

## Детали по коллекциям

### 00 — Health check (Backend + Same Bank) — ✅ PASS

Запросов: 2 · Проверок: 2 · упало проверок: 0 · 645 мс

| # | Запрос | Метод | Endpoint | Код | Время | Проверки |
|---:|---|---|---|---|---:|---|
| 1 | 01 — Backend health | `GET` | `http://localhost:8080/actuator/health` | 200 OK | 22 мс | 1/1 ✓ |
| 2 | 02 — Same Bank health | `GET` | `http://localhost:8081/actuator/health` | 200 OK | 6 мс | 1/1 ✓ |

### 01 — POST /v1/auth/login — ✅ PASS

Запросов: 4 · Проверок: 7 · упало проверок: 0 · 1.4 с

| # | Запрос | Метод | Endpoint | Код | Время | Проверки |
|---:|---|---|---|---|---:|---|
| 1 | 01 — Успешный вход | `POST` | `http://localhost:8080/v1/auth/login` | 200 OK | 235 мс | 3/3 ✓ |
| 2 | 02 — Неверный пароль | `POST` | `http://localhost:8080/v1/auth/login` | 401 Unauthorized | 211 мс | 1/1 ✓ |
| 3 | 03 — Пустой login | `POST` | `http://localhost:8080/v1/auth/login` | 400 Bad Request | 5 мс | 1/1 ✓ |
| 4 | 04 — Login в верхнем регистре | `POST` | `http://localhost:8080/v1/auth/login` | 200 OK | 211 мс | 2/2 ✓ |

### 02 — GET /v1/auth/me — ✅ PASS

Запросов: 4 · Проверок: 5 · упало проверок: 0 · 820 мс

| # | Запрос | Метод | Endpoint | Код | Время | Проверки |
|---:|---|---|---|---|---:|---|
| 1 | 01 — Текущий пользователь | `GET` | `http://localhost:8080/v1/auth/me` | 200 OK | 23 мс | 2/2 ✓ |
| 2 | 02 — Без токена | `GET` | `http://localhost:8080/v1/auth/me` | 401 Unauthorized | 3 мс | 1/1 ✓ |
| 3 | 03 — Поддельный JWT | `GET` | `http://localhost:8080/v1/auth/me` | 401 Unauthorized | 3 мс | 1/1 ✓ |
| 4 | 04 — Basic вместо Bearer | `GET` | `http://localhost:8080/v1/auth/me` | 401 Unauthorized | 3 мс | 1/1 ✓ |

### 03 — GET /v1/categories — ✅ PASS

Запросов: 4 · Проверок: 6 · упало проверок: 0 · 821 мс

| # | Запрос | Метод | Endpoint | Код | Время | Проверки |
|---:|---|---|---|---|---:|---|
| 1 | 01 — Список категорий | `GET` | `http://localhost:8080/v1/categories` | 200 OK | 25 мс | 2/2 ✓ |
| 2 | 02 — Без токена | `GET` | `http://localhost:8080/v1/categories` | 401 Unauthorized | 3 мс | 1/1 ✓ |
| 3 | 03 — Некорректный JWT | `GET` | `http://localhost:8080/v1/categories` | 401 Unauthorized | 4 мс | 1/1 ✓ |
| 4 | 04 — Bearer в нижнем регистре | `GET` | `http://localhost:8080/v1/categories` | 200 OK | 5 мс | 2/2 ✓ |

### 04 — POST /v1/goals — ✅ PASS

Запросов: 4 · Проверок: 5 · упало проверок: 0 · 837 мс

| # | Запрос | Метод | Endpoint | Код | Время | Проверки |
|---:|---|---|---|---|---:|---|
| 1 | 01 — Создать цель | `POST` | `http://localhost:8080/v1/goals` | 201 Created | 30 мс | 2/2 ✓ |
| 2 | 02 — Нулевая сумма | `POST` | `http://localhost:8080/v1/goals` | 400 Bad Request | 6 мс | 1/1 ✓ |
| 3 | 03 — Некорректная валюта | `POST` | `http://localhost:8080/v1/goals` | 400 Bad Request | 7 мс | 1/1 ✓ |
| 4 | 04 — Прошедшая targetDate | `POST` | `http://localhost:8080/v1/goals` | 400 Bad Request | 6 мс | 1/1 ✓ |

### 05 — GET /v1/goals — ✅ PASS

Запросов: 4 · Проверок: 7 · упало проверок: 0 · 822 мс

| # | Запрос | Метод | Endpoint | Код | Время | Проверки |
|---:|---|---|---|---|---:|---|
| 1 | 01 — Список целей | `GET` | `http://localhost:8080/v1/goals?limit=50` | 200 OK | 25 мс | 3/3 ✓ |
| 2 | 02 — Фильтр активных целей | `GET` | `http://localhost:8080/v1/goals?status=ACTIVE&limit=50` | 200 OK | 7 мс | 2/2 ✓ |
| 3 | 03 — Неизвестный статус | `GET` | `http://localhost:8080/v1/goals?status=UNKNOWN` | 400 Bad Request | 6 мс | 1/1 ✓ |
| 4 | 04 — Некорректный cursor | `GET` | `http://localhost:8080/v1/goals?cursor=not-a-valid-cursor` | 400 Bad Request | 9 мс | 1/1 ✓ |

### 06 — GET /v1/goals/{goalId} — ✅ PASS

Запросов: 4 · Проверок: 5 · упало проверок: 0 · 837 мс

| # | Запрос | Метод | Endpoint | Код | Время | Проверки |
|---:|---|---|---|---|---:|---|
| 1 | 01 — Получить созданную цель | `GET` | `http://localhost:8080/v1/goals/80b46dd6-6144-4066-b8ca-ff60926f98fa` | 200 OK | 24 мс | 2/2 ✓ |
| 2 | 02 — Несуществующая цель | `GET` | `http://localhost:8080/v1/goals/00000000-0000-4000-8000-000000000001` | 404 Not Found | 6 мс | 1/1 ✓ |
| 3 | 03 — Некорректный UUID | `GET` | `http://localhost:8080/v1/goals/not-a-uuid` | 400 Bad Request | 7 мс | 1/1 ✓ |
| 4 | 04 — Без токена | `GET` | `http://localhost:8080/v1/goals/80b46dd6-6144-4066-b8ca-ff60926f98fa` | 401 Unauthorized | 5 мс | 1/1 ✓ |

### 07 — POST /v1/goals/{goalId}/contributions — ✅ PASS

Запросов: 4 · Проверок: 6 · упало проверок: 0 · 837 мс

| # | Запрос | Метод | Endpoint | Код | Время | Проверки |
|---:|---|---|---|---|---:|---|
| 1 | 01 — Малое пополнение | `POST` | `http://localhost:8080/v1/goals/80b46dd6-6144-4066-b8ca-ff60926f98fa/contributions` | 201 Created | 35 мс | 2/2 ✓ |
| 2 | 02 — Некорректная сумма | `POST` | `http://localhost:8080/v1/goals/80b46dd6-6144-4066-b8ca-ff60926f98fa/contributions` | 400 Bad Request | 6 мс | 1/1 ✓ |
| 3 | 03 — Довести цель до выполнения | `POST` | `http://localhost:8080/v1/goals/80b46dd6-6144-4066-b8ca-ff60926f98fa/contributions` | 201 Created | 10 мс | 2/2 ✓ |
| 4 | 04 — Пополнение завершённой цели | `POST` | `http://localhost:8080/v1/goals/80b46dd6-6144-4066-b8ca-ff60926f98fa/contributions` | 409 Conflict | 7 мс | 1/1 ✓ |

### 08 — POST /v1/sync/bank-connections/{connectionId} — ✅ PASS

Запросов: 4 · Проверок: 7 · упало проверок: 0 · 1.6 с

| # | Запрос | Метод | Endpoint | Код | Время | Проверки |
|---:|---|---|---|---|---:|---|
| 1 | 01 — Запустить синхронизацию | `POST` | `http://localhost:8080/v1/sync/bank-connections/cec7646b-32e1-4f41-8cb1-d0e54b69686f?month=2026-12` | 200 OK | 417 мс | 2/2 ✓ |
| 2 | 02 — Неверный формат месяца | `POST` | `http://localhost:8080/v1/sync/bank-connections/cec7646b-32e1-4f41-8cb1-d0e54b69686f?month=2026-99` | 400 Bad Request | 6 мс | 1/1 ✓ |
| 3 | 03 — Подключение не найдено | `POST` | `http://localhost:8080/v1/sync/bank-connections/00000000-0000-4000-8000-000000000005?month=2026-12` | 404 Not Found | 9 мс | 1/1 ✓ |
| 4 | 04 — Повторная синхронизация | `POST` | `http://localhost:8080/v1/sync/bank-connections/cec7646b-32e1-4f41-8cb1-d0e54b69686f?month=2026-12` | 200 OK | 375 мс | 3/3 ✓ |

### 09 — GET /v1/transactions — ✅ PASS

Запросов: 4 · Проверок: 7 · упало проверок: 0 · 869 мс

| # | Запрос | Метод | Endpoint | Код | Время | Проверки |
|---:|---|---|---|---|---:|---|
| 1 | 01 — Транзакции за месяц | `GET` | `http://localhost:8080/v1/transactions?month=2026-12&limit=10` | 200 OK | 23 мс | 3/3 ✓ |
| 2 | 02 — Только расходы | `GET` | `http://localhost:8080/v1/transactions?month=2026-12&limit=50&type=EXPENSE` | 200 OK | 9 мс | 2/2 ✓ |
| 3 | 03 — Неизвестный тип | `GET` | `http://localhost:8080/v1/transactions?month=2026-12&type=REFUND` | 400 Bad Request | 6 мс | 1/1 ✓ |
| 4 | 04 — Некорректный cursor | `GET` | `http://localhost:8080/v1/transactions?month=2026-12&cursor=bad-cursor` | 400 Bad Request | 7 мс | 1/1 ✓ |

### 10 — GET /v1/transactions/{transactionId} — ✅ PASS

Запросов: 4 · Проверок: 5 · упало проверок: 0 · 834 мс

| # | Запрос | Метод | Endpoint | Код | Время | Проверки |
|---:|---|---|---|---|---:|---|
| 1 | 01 — Получить транзакцию | `GET` | `http://localhost:8080/v1/transactions/d41c0915-d50c-463c-a31e-f51520cec89c` | 200 OK | 24 мс | 2/2 ✓ |
| 2 | 02 — Несуществующий UUID | `GET` | `http://localhost:8080/v1/transactions/00000000-0000-4000-8000-000000000002` | 404 Not Found | 7 мс | 1/1 ✓ |
| 3 | 03 — Некорректный UUID | `GET` | `http://localhost:8080/v1/transactions/not-a-uuid` | 400 Bad Request | 6 мс | 1/1 ✓ |
| 4 | 04 — Без токена | `GET` | `http://localhost:8080/v1/transactions/d41c0915-d50c-463c-a31e-f51520cec89c` | 401 Unauthorized | 6 мс | 1/1 ✓ |

### 11 — PUT /v1/transactions/{transactionId}/category — ✅ PASS

Запросов: 4 · Проверок: 5 · упало проверок: 0 · 867 мс

| # | Запрос | Метод | Endpoint | Код | Время | Проверки |
|---:|---|---|---|---|---:|---|
| 1 | 01 — Изменить категорию | `PUT` | `http://localhost:8080/v1/transactions/d41c0915-d50c-463c-a31e-f51520cec89c/category` | 200 OK | 29 мс | 2/2 ✓ |
| 2 | 02 — Старая версия | `PUT` | `http://localhost:8080/v1/transactions/d41c0915-d50c-463c-a31e-f51520cec89c/category` | 409 Conflict | 8 мс | 1/1 ✓ |
| 3 | 03 — Отрицательная версия | `PUT` | `http://localhost:8080/v1/transactions/d41c0915-d50c-463c-a31e-f51520cec89c/category` | 400 Bad Request | 7 мс | 1/1 ✓ |
| 4 | 04 — Транзакция не найдена | `PUT` | `http://localhost:8080/v1/transactions/00000000-0000-4000-8000-000000000003/category` | 404 Not Found | 9 мс | 1/1 ✓ |

### 12 — POST /v1/budgets — ✅ PASS

Запросов: 4 · Проверок: 6 · упало проверок: 0 · 867 мс

| # | Запрос | Метод | Endpoint | Код | Время | Проверки |
|---:|---|---|---|---|---:|---|
| 1 | 01 — Создать бюджет | `POST` | `http://localhost:8080/v1/budgets` | 201 Created | 28 мс | 2/2 ✓ |
| 2 | 02 — Идемпотентный повтор | `POST` | `http://localhost:8080/v1/budgets` | 201 Created | 7 мс | 2/2 ✓ |
| 3 | 03 — Ключ с изменённым payload | `POST` | `http://localhost:8080/v1/budgets` | 409 Conflict | 6 мс | 1/1 ✓ |
| 4 | 04 — Без Idempotency-Key | `POST` | `http://localhost:8080/v1/budgets` | 400 Bad Request | 6 мс | 1/1 ✓ |

### 13 — GET /v1/budgets/{budgetId} — ✅ PASS

Запросов: 4 · Проверок: 5 · упало проверок: 0 · 835 мс

| # | Запрос | Метод | Endpoint | Код | Время | Проверки |
|---:|---|---|---|---|---:|---|
| 1 | 01 — Получить бюджет | `GET` | `http://localhost:8080/v1/budgets/caa0ae9f-a6b7-420a-9bb6-eb4833b6ac6b` | 200 OK | 25 мс | 2/2 ✓ |
| 2 | 02 — Бюджет не найден | `GET` | `http://localhost:8080/v1/budgets/00000000-0000-4000-8000-000000000004` | 404 Not Found | 6 мс | 1/1 ✓ |
| 3 | 03 — Некорректный UUID | `GET` | `http://localhost:8080/v1/budgets/not-a-uuid` | 400 Bad Request | 6 мс | 1/1 ✓ |
| 4 | 04 — Без токена | `GET` | `http://localhost:8080/v1/budgets/caa0ae9f-a6b7-420a-9bb6-eb4833b6ac6b` | 401 Unauthorized | 5 мс | 1/1 ✓ |

### 14 — PUT /v1/budgets/{budgetId} — ✅ PASS

Запросов: 4 · Проверок: 5 · упало проверок: 0 · 852 мс

| # | Запрос | Метод | Endpoint | Код | Время | Проверки |
|---:|---|---|---|---|---:|---|
| 1 | 01 — Обновить бюджет | `PUT` | `http://localhost:8080/v1/budgets/caa0ae9f-a6b7-420a-9bb6-eb4833b6ac6b` | 200 OK | 27 мс | 2/2 ✓ |
| 2 | 02 — Конфликт версии | `PUT` | `http://localhost:8080/v1/budgets/caa0ae9f-a6b7-420a-9bb6-eb4833b6ac6b` | 409 Conflict | 6 мс | 1/1 ✓ |
| 3 | 03 — Некорректная сумма allocations | `PUT` | `http://localhost:8080/v1/budgets/caa0ae9f-a6b7-420a-9bb6-eb4833b6ac6b` | 422 Unprocessable Entity (WebDAV) (RFC 4918) | 6 мс | 1/1 ✓ |
| 4 | 04 — Нулевая версия | `PUT` | `http://localhost:8080/v1/budgets/caa0ae9f-a6b7-420a-9bb6-eb4833b6ac6b` | 400 Bad Request | 5 мс | 1/1 ✓ |

### 15 — GET Same Bank /v1/users/{externalUserId}/transactions — ✅ PASS

Запросов: 4 · Проверок: 6 · упало проверок: 0 · 838 мс

| # | Запрос | Метод | Endpoint | Код | Время | Проверки |
|---:|---|---|---|---|---:|---|
| 1 | 01 — Первая страница | `GET` | `http://localhost:8081/v1/users/ext-user-1/transactions?month=2026-12&limit=10` | 200 OK | 20 мс | 2/2 ✓ |
| 2 | 02 — Следующая страница | `GET` | `http://localhost:8081/v1/users/ext-user-1/transactions?month=2026-12&limit=10&cursor=MjAyNi0xMi0wMlQyMTowMFp8dHhuLTAwOQ` | 200 OK | 4 мс | 2/2 ✓ |
| 3 | 03 — Некорректный month | `GET` | `http://localhost:8081/v1/users/ext-user-1/transactions?month=2026-99` | 400 Bad Request | 9 мс | 1/1 ✓ |
| 4 | 04 — Без service token | `GET` | `http://localhost:8081/v1/users/ext-user-1/transactions?month=2026-12` | 401 Unauthorized | 4 мс | 1/1 ✓ |

### 16 — POST Same Bank /test/users/{externalUserId}/transactions — ✅ PASS

Запросов: 4 · Проверок: 5 · упало проверок: 0 · 900 мс

| # | Запрос | Метод | Endpoint | Код | Время | Проверки |
|---:|---|---|---|---|---:|---|
| 1 | 01 — Добавить операцию | `POST` | `http://localhost:8081/test/users/ext-user-1/transactions` | 200 OK | 24 мс | 1/1 ✓ |
| 2 | 02 — Повторная отправка того же payload | `POST` | `http://localhost:8081/test/users/ext-user-1/transactions` | 200 OK | 4 мс | 1/1 ✓ |
| 3 | 03 — Upsert с тем же id и другой суммой | `GET` | `http://localhost:8081/v1/users/ext-user-1/transactions?month=2026-12&limit=200` | 200 OK | 5 мс | 2/2 ✓ |
| 4 | 04 — Без service token | `POST` | `http://localhost:8081/test/users/ext-user-1/transactions` | 401 Unauthorized | 5 мс | 1/1 ✓ |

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

