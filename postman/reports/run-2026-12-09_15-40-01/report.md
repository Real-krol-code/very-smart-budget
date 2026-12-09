# Postman E2E (newman) — FAIL

> **Отчёт о системном прогоне Postman-коллекций.**
>
> **Окружение:** `Finance App — local` · **baseUrl:** `http://localhost:8080` · **Same Bank:** `http://localhost:8081`
> **Ветка:** `—` · **commit:** `—` · **connectionId:** `cec7646b-32e1-4f41-8cb1-d0e54b69686f`
> **Сгенерировано:** 09.12.2026 15:40:43 UTC

## Сводка

| Показатель | Значение |
|---|---:|
| Коллекций | 17 |
| Запросов | 67 |
| Упавших запросов | 5 |
| Проверок (assertions) | 94 |
| Упавших проверок | 7 |
| Ошибок запросов/скриптов | 2 |
| Длительность | 15.9 с |

## Коллекции

| № | Коллекция | Запросы | Проверки | Статус | Время |
|---:|---|---:|---:|---|---:|
| 00 | Health check (Backend + Same Bank) | 2 / 0 | 2 / 0 | ✅ PASS | 817 мс |
| 01 | POST /v1/auth/login | 4 / 0 | 7 / 0 | ✅ PASS | 1.6 с |
| 02 | GET /v1/auth/me | 4 / 0 | 5 / 0 | ✅ PASS | 867 мс |
| 03 | GET /v1/categories | 4 / 0 | 6 / 0 | ✅ PASS | 853 мс |
| 04 | POST /v1/goals | 4 / 1 | 3 / 0 | ❌ FAIL | 841 мс |
| 05 | GET /v1/goals | 4 / 0 | 7 / 0 | ✅ PASS | 845 мс |
| 06 | GET /v1/goals/{goalId} | 4 / 1 | 5 / 2 | ❌ FAIL | 843 мс |
| 07 | POST /v1/goals/{goalId}/contributions | 4 / 3 | 6 / 5 | ❌ FAIL | 876 мс |
| 08 | POST /v1/sync/bank-connections/{connectionId} | 4 / 0 | 7 / 0 | ✅ PASS | 1.5 с |
| 09 | GET /v1/transactions | 4 / 0 | 7 / 0 | ✅ PASS | 886 мс |
| 10 | GET /v1/transactions/{transactionId} | 4 / 0 | 5 / 0 | ✅ PASS | 834 мс |
| 11 | PUT /v1/transactions/{transactionId}/category | 4 / 0 | 5 / 0 | ✅ PASS | 851 мс |
| 12 | POST /v1/budgets | 4 / 0 | 6 / 0 | ✅ PASS | 834 мс |
| 13 | GET /v1/budgets/{budgetId} | 4 / 0 | 5 / 0 | ✅ PASS | 851 мс |
| 14 | PUT /v1/budgets/{budgetId} | 4 / 0 | 5 / 0 | ✅ PASS | 882 мс |
| 15 | GET Same Bank /v1/users/{externalUserId}/transactions | 4 / 0 | 6 / 0 | ✅ PASS | 883 мс |
| 16 | POST Same Bank /test/users/{externalUserId}/transactions | 5 / 0 | 7 / 0 | ✅ PASS | 930 мс |

_Формат «запросы» и «проверки»: всего / упало._

## Детали по коллекциям

### 00 — Health check (Backend + Same Bank) — ✅ PASS

Запросов: 2 · Проверок: 2 · упало проверок: 0 · 817 мс

| # | Запрос | Метод | Endpoint | Код | Время | Проверки |
|---:|---|---|---|---|---:|---|
| 1 | 01 — Backend health | `GET` | `http://localhost:8080/actuator/health` | 200 OK | 28 мс | 1/1 ✓ |
| 2 | 02 — Same Bank health | `GET` | `http://localhost:8081/actuator/health` | 200 OK | 8 мс | 1/1 ✓ |

### 01 — POST /v1/auth/login — ✅ PASS

Запросов: 4 · Проверок: 7 · упало проверок: 0 · 1.6 с

| # | Запрос | Метод | Endpoint | Код | Время | Проверки |
|---:|---|---|---|---|---:|---|
| 1 | 01 — Успешный вход | `POST` | `http://localhost:8080/v1/auth/login` | 200 OK | 338 мс | 3/3 ✓ |
| 2 | 02 — Неверный пароль | `POST` | `http://localhost:8080/v1/auth/login` | 401 Unauthorized | 216 мс | 1/1 ✓ |
| 3 | 03 — Пустой login | `POST` | `http://localhost:8080/v1/auth/login` | 400 Bad Request | 10 мс | 1/1 ✓ |
| 4 | 04 — Login в верхнем регистре | `POST` | `http://localhost:8080/v1/auth/login` | 200 OK | 214 мс | 2/2 ✓ |

### 02 — GET /v1/auth/me — ✅ PASS

Запросов: 4 · Проверок: 5 · упало проверок: 0 · 867 мс

| # | Запрос | Метод | Endpoint | Код | Время | Проверки |
|---:|---|---|---|---|---:|---|
| 1 | 01 — Текущий пользователь | `GET` | `http://localhost:8080/v1/auth/me` | 200 OK | 54 мс | 2/2 ✓ |
| 2 | 02 — Без токена | `GET` | `http://localhost:8080/v1/auth/me` | 401 Unauthorized | 7 мс | 1/1 ✓ |
| 3 | 03 — Поддельный JWT | `GET` | `http://localhost:8080/v1/auth/me` | 401 Unauthorized | 5 мс | 1/1 ✓ |
| 4 | 04 — Basic вместо Bearer | `GET` | `http://localhost:8080/v1/auth/me` | 401 Unauthorized | 4 мс | 1/1 ✓ |

### 03 — GET /v1/categories — ✅ PASS

Запросов: 4 · Проверок: 6 · упало проверок: 0 · 853 мс

| # | Запрос | Метод | Endpoint | Код | Время | Проверки |
|---:|---|---|---|---|---:|---|
| 1 | 01 — Список категорий | `GET` | `http://localhost:8080/v1/categories` | 200 OK | 32 мс | 2/2 ✓ |
| 2 | 02 — Без токена | `GET` | `http://localhost:8080/v1/categories` | 401 Unauthorized | 4 мс | 1/1 ✓ |
| 3 | 03 — Некорректный JWT | `GET` | `http://localhost:8080/v1/categories` | 401 Unauthorized | 5 мс | 1/1 ✓ |
| 4 | 04 — Bearer в нижнем регистре | `GET` | `http://localhost:8080/v1/categories` | 200 OK | 7 мс | 2/2 ✓ |

### 04 — POST /v1/goals — ❌ FAIL

Запросов: 4 · Проверок: 3 · упало проверок: 0 · 841 мс

| # | Запрос | Метод | Endpoint | Код | Время | Проверки |
|---:|---|---|---|---|---:|---|
| 1 | 01 — Создать цель | `POST` | `http://localhost:8080/v1/goals` | 201 Created | 41 мс | — |
| 2 | 02 — Нулевая сумма | `POST` | `http://localhost:8080/v1/goals` | 400 Bad Request | 10 мс | 1/1 ✓ |
| 3 | 03 — Некорректная валюта | `POST` | `http://localhost:8080/v1/goals` | 400 Bad Request | 9 мс | 1/1 ✓ |
| 4 | 04 — Прошедшая targetDate | `POST` | `http://localhost:8080/v1/goals` | 400 Bad Request | 7 мс | 1/1 ✓ |

**Ошибки и упавшие проверки**

- `01 — Создать цель`: Identifier 'data' has already been declared

<details>
<summary>Тела запросов и ответов упавших шагов</summary>

#### 01 — Создать цель

```http
{
  "name": "QA накопительная цель",
  "description": "Тестовая цель для Postman",
  "targetAmount": 100000,
  "currency": "RUB",
  "targetDate": "2030-12-31"
}
```

```json
{"id":"20e7dab7-ade1-46e1-9fd3-3608662b7db8","name":"QA накопительная цель","description":"Тестовая цель для Postman","targetAmount":100000.0000,"currency":"RUB","targetDate":"2030-12-31","status":"ACTIVE","createdAt":"2026-12-09T15:40:32.489346Z","savedAmount":0,"remainingAmount":100000.0000,"progressPercent":0.00,"daysLeft":1483,"monthsLeft":50,"recommendedMonthlyContribution":2000.00,"achieved":false,"overdue":false}
```

</details>

### 05 — GET /v1/goals — ✅ PASS

Запросов: 4 · Проверок: 7 · упало проверок: 0 · 845 мс

| # | Запрос | Метод | Endpoint | Код | Время | Проверки |
|---:|---|---|---|---|---:|---|
| 1 | 01 — Список целей | `GET` | `http://localhost:8080/v1/goals?limit=50` | 200 OK | 30 мс | 3/3 ✓ |
| 2 | 02 — Фильтр активных целей | `GET` | `http://localhost:8080/v1/goals?status=ACTIVE&limit=50` | 200 OK | 8 мс | 2/2 ✓ |
| 3 | 03 — Неизвестный статус | `GET` | `http://localhost:8080/v1/goals?status=UNKNOWN` | 400 Bad Request | 14 мс | 1/1 ✓ |
| 4 | 04 — Некорректный cursor | `GET` | `http://localhost:8080/v1/goals?cursor=not-a-valid-cursor` | 400 Bad Request | 9 мс | 1/1 ✓ |

### 06 — GET /v1/goals/{goalId} — ❌ FAIL

Запросов: 4 · Проверок: 5 · упало проверок: 2 · 843 мс

| # | Запрос | Метод | Endpoint | Код | Время | Проверки |
|---:|---|---|---|---|---:|---|
| 1 | 01 — Получить созданную цель | `GET` | `http://localhost:8080/v1/goals/` | 404 Not Found | 28 мс | 0/2 ✗ |
| 2 | 02 — Несуществующая цель | `GET` | `http://localhost:8080/v1/goals/00000000-0000-4000-8000-000000000001` | 404 Not Found | 9 мс | 1/1 ✓ |
| 3 | 03 — Некорректный UUID | `GET` | `http://localhost:8080/v1/goals/not-a-uuid` | 400 Bad Request | 9 мс | 1/1 ✓ |
| 4 | 04 — Без токена | `GET` | `http://localhost:8080/v1/goals/` | 401 Unauthorized | 6 мс | 1/1 ✓ |

**Ошибки и упавшие проверки**

- `01 — Получить созданную цель` → «HTTP 200»: expected response to have status code 200 but got 404
- `01 — Получить созданную цель` → «Requested goal returned»: expected undefined to deeply equal ''

<details>
<summary>Тела запросов и ответов упавших шагов</summary>

#### 01 — Получить созданную цель

```json
{"timestamp":"2026-12-09T15:40:34.168Z","status":404,"error":"Not Found","path":"/v1/goals/"}
```

</details>

### 07 — POST /v1/goals/{goalId}/contributions — ❌ FAIL

Запросов: 4 · Проверок: 6 · упало проверок: 5 · 876 мс

| # | Запрос | Метод | Endpoint | Код | Время | Проверки |
|---:|---|---|---|---|---:|---|
| 1 | 01 — Малое пополнение | `POST` | `http://localhost:8080/v1/goals//contributions` | 400 Bad Request | 22 мс | 0/2 ✗ |
| 2 | 02 — Некорректная сумма | `POST` | `http://localhost:8080/v1/goals//contributions` | 400 Bad Request | 7 мс | 1/1 ✓ |
| 3 | 03 — Довести цель до выполнения | `POST` | `http://localhost:8080/v1/goals//contributions` | 400 Bad Request | 6 мс | 0/2 ✗ |
| 4 | 04 — Пополнение завершённой цели | `POST` | `http://localhost:8080/v1/goals//contributions` | 400 Bad Request | 5 мс | 0/1 ✗ |

**Ошибки и упавшие проверки**

- `01 — Малое пополнение`: Cannot read properties of undefined (reading 'id')
- `01 — Малое пополнение` → «HTTP 201»: expected response to have status code 201 but got 400
- `01 — Малое пополнение` → «Contribution and updated goal returned»: Cannot read properties of undefined (reading 'id')
- `03 — Довести цель до выполнения` → «HTTP 201»: expected response to have status code 201 but got 400
- `03 — Довести цель до выполнения` → «Goal completed when target reached»: Cannot read properties of undefined (reading 'achieved')
- `04 — Пополнение завершённой цели` → «HTTP 409»: expected response to have status code 409 but got 400

<details>
<summary>Тела запросов и ответов упавших шагов</summary>

#### 01 — Малое пополнение

```http
{
  "amount": 1,
  "note": "Первый тестовый взнос"
}
```

```json
{"timestamp":"2026-12-09T15:40:35.015Z","status":400,"error":"Bad Request","path":"/v1/goals//contributions"}
```

#### 03 — Довести цель до выполнения

```http
{
  "amount": 100000,
  "note": "Достижение целевой суммы"
}
```

```json
{"timestamp":"2026-12-09T15:40:35.224Z","status":400,"error":"Bad Request","path":"/v1/goals//contributions"}
```

#### 04 — Пополнение завершённой цели

```http
{
  "amount": 1,
  "note": "Should be rejected"
}
```

```json
{"timestamp":"2026-12-09T15:40:35.316Z","status":400,"error":"Bad Request","path":"/v1/goals//contributions"}
```

</details>

### 08 — POST /v1/sync/bank-connections/{connectionId} — ✅ PASS

Запросов: 4 · Проверок: 7 · упало проверок: 0 · 1.5 с

| # | Запрос | Метод | Endpoint | Код | Время | Проверки |
|---:|---|---|---|---|---:|---|
| 1 | 01 — Запустить синхронизацию | `POST` | `http://localhost:8080/v1/sync/bank-connections/cec7646b-32e1-4f41-8cb1-d0e54b69686f?month=2026-12` | 200 OK | 391 мс | 2/2 ✓ |
| 2 | 02 — Неверный формат месяца | `POST` | `http://localhost:8080/v1/sync/bank-connections/cec7646b-32e1-4f41-8cb1-d0e54b69686f?month=2026-99` | 400 Bad Request | 8 мс | 1/1 ✓ |
| 3 | 03 — Подключение не найдено | `POST` | `http://localhost:8080/v1/sync/bank-connections/00000000-0000-4000-8000-000000000005?month=2026-12` | 404 Not Found | 10 мс | 1/1 ✓ |
| 4 | 04 — Повторная синхронизация | `POST` | `http://localhost:8080/v1/sync/bank-connections/cec7646b-32e1-4f41-8cb1-d0e54b69686f?month=2026-12` | 200 OK | 233 мс | 3/3 ✓ |

### 09 — GET /v1/transactions — ✅ PASS

Запросов: 4 · Проверок: 7 · упало проверок: 0 · 886 мс

| # | Запрос | Метод | Endpoint | Код | Время | Проверки |
|---:|---|---|---|---|---:|---|
| 1 | 01 — Транзакции за месяц | `GET` | `http://localhost:8080/v1/transactions?month=2026-12&limit=10` | 200 OK | 30 мс | 3/3 ✓ |
| 2 | 02 — Только расходы | `GET` | `http://localhost:8080/v1/transactions?month=2026-12&limit=50&type=EXPENSE` | 200 OK | 12 мс | 2/2 ✓ |
| 3 | 03 — Неизвестный тип | `GET` | `http://localhost:8080/v1/transactions?month=2026-12&type=REFUND` | 400 Bad Request | 12 мс | 1/1 ✓ |
| 4 | 04 — Некорректный cursor | `GET` | `http://localhost:8080/v1/transactions?month=2026-12&cursor=bad-cursor` | 400 Bad Request | 7 мс | 1/1 ✓ |

### 10 — GET /v1/transactions/{transactionId} — ✅ PASS

Запросов: 4 · Проверок: 5 · упало проверок: 0 · 834 мс

| # | Запрос | Метод | Endpoint | Код | Время | Проверки |
|---:|---|---|---|---|---:|---|
| 1 | 01 — Получить транзакцию | `GET` | `http://localhost:8080/v1/transactions/d41c0915-d50c-463c-a31e-f51520cec89c` | 200 OK | 29 мс | 2/2 ✓ |
| 2 | 02 — Несуществующий UUID | `GET` | `http://localhost:8080/v1/transactions/00000000-0000-4000-8000-000000000002` | 404 Not Found | 8 мс | 1/1 ✓ |
| 3 | 03 — Некорректный UUID | `GET` | `http://localhost:8080/v1/transactions/not-a-uuid` | 400 Bad Request | 7 мс | 1/1 ✓ |
| 4 | 04 — Без токена | `GET` | `http://localhost:8080/v1/transactions/d41c0915-d50c-463c-a31e-f51520cec89c` | 401 Unauthorized | 6 мс | 1/1 ✓ |

### 11 — PUT /v1/transactions/{transactionId}/category — ✅ PASS

Запросов: 4 · Проверок: 5 · упало проверок: 0 · 851 мс

| # | Запрос | Метод | Endpoint | Код | Время | Проверки |
|---:|---|---|---|---|---:|---|
| 1 | 01 — Изменить категорию | `PUT` | `http://localhost:8080/v1/transactions/d41c0915-d50c-463c-a31e-f51520cec89c/category` | 200 OK | 33 мс | 2/2 ✓ |
| 2 | 02 — Старая версия | `PUT` | `http://localhost:8080/v1/transactions/d41c0915-d50c-463c-a31e-f51520cec89c/category` | 409 Conflict | 9 мс | 1/1 ✓ |
| 3 | 03 — Отрицательная версия | `PUT` | `http://localhost:8080/v1/transactions/d41c0915-d50c-463c-a31e-f51520cec89c/category` | 400 Bad Request | 6 мс | 1/1 ✓ |
| 4 | 04 — Транзакция не найдена | `PUT` | `http://localhost:8080/v1/transactions/00000000-0000-4000-8000-000000000003/category` | 404 Not Found | 10 мс | 1/1 ✓ |

### 12 — POST /v1/budgets — ✅ PASS

Запросов: 4 · Проверок: 6 · упало проверок: 0 · 834 мс

| # | Запрос | Метод | Endpoint | Код | Время | Проверки |
|---:|---|---|---|---|---:|---|
| 1 | 01 — Создать бюджет | `POST` | `http://localhost:8080/v1/budgets` | 201 Created | 41 мс | 2/2 ✓ |
| 2 | 02 — Идемпотентный повтор | `POST` | `http://localhost:8080/v1/budgets` | 201 Created | 7 мс | 2/2 ✓ |
| 3 | 03 — Ключ с изменённым payload | `POST` | `http://localhost:8080/v1/budgets` | 409 Conflict | 7 мс | 1/1 ✓ |
| 4 | 04 — Без Idempotency-Key | `POST` | `http://localhost:8080/v1/budgets` | 400 Bad Request | 6 мс | 1/1 ✓ |

### 13 — GET /v1/budgets/{budgetId} — ✅ PASS

Запросов: 4 · Проверок: 5 · упало проверок: 0 · 851 мс

| # | Запрос | Метод | Endpoint | Код | Время | Проверки |
|---:|---|---|---|---|---:|---|
| 1 | 01 — Получить бюджет | `GET` | `http://localhost:8080/v1/budgets/a50cc3aa-64a5-48fd-8c0f-f9d1ac8dc8ec` | 200 OK | 28 мс | 2/2 ✓ |
| 2 | 02 — Бюджет не найден | `GET` | `http://localhost:8080/v1/budgets/00000000-0000-4000-8000-000000000004` | 404 Not Found | 7 мс | 1/1 ✓ |
| 3 | 03 — Некорректный UUID | `GET` | `http://localhost:8080/v1/budgets/not-a-uuid` | 400 Bad Request | 7 мс | 1/1 ✓ |
| 4 | 04 — Без токена | `GET` | `http://localhost:8080/v1/budgets/a50cc3aa-64a5-48fd-8c0f-f9d1ac8dc8ec` | 401 Unauthorized | 5 мс | 1/1 ✓ |

### 14 — PUT /v1/budgets/{budgetId} — ✅ PASS

Запросов: 4 · Проверок: 5 · упало проверок: 0 · 882 мс

| # | Запрос | Метод | Endpoint | Код | Время | Проверки |
|---:|---|---|---|---|---:|---|
| 1 | 01 — Обновить бюджет | `PUT` | `http://localhost:8080/v1/budgets/a50cc3aa-64a5-48fd-8c0f-f9d1ac8dc8ec` | 200 OK | 29 мс | 2/2 ✓ |
| 2 | 02 — Конфликт версии | `PUT` | `http://localhost:8080/v1/budgets/a50cc3aa-64a5-48fd-8c0f-f9d1ac8dc8ec` | 409 Conflict | 7 мс | 1/1 ✓ |
| 3 | 03 — Некорректная сумма allocations | `PUT` | `http://localhost:8080/v1/budgets/a50cc3aa-64a5-48fd-8c0f-f9d1ac8dc8ec` | 422 Unprocessable Entity (WebDAV) (RFC 4918) | 7 мс | 1/1 ✓ |
| 4 | 04 — Нулевая версия | `PUT` | `http://localhost:8080/v1/budgets/a50cc3aa-64a5-48fd-8c0f-f9d1ac8dc8ec` | 400 Bad Request | 5 мс | 1/1 ✓ |

### 15 — GET Same Bank /v1/users/{externalUserId}/transactions — ✅ PASS

Запросов: 4 · Проверок: 6 · упало проверок: 0 · 883 мс

| # | Запрос | Метод | Endpoint | Код | Время | Проверки |
|---:|---|---|---|---|---:|---|
| 1 | 01 — Первая страница | `GET` | `http://localhost:8081/v1/users/ext-user-1/transactions?month=2026-12&limit=10` | 200 OK | 20 мс | 2/2 ✓ |
| 2 | 02 — Следующая страница | `GET` | `http://localhost:8081/v1/users/ext-user-1/transactions?month=2026-12&limit=10&cursor=MjAyNi0xMi0wMlQyMTowMFp8dHhuLTAwOQ` | 200 OK | 5 мс | 2/2 ✓ |
| 3 | 03 — Некорректный month | `GET` | `http://localhost:8081/v1/users/ext-user-1/transactions?month=2026-99` | 400 Bad Request | 16 мс | 1/1 ✓ |
| 4 | 04 — Без service token | `GET` | `http://localhost:8081/v1/users/ext-user-1/transactions?month=2026-12` | 401 Unauthorized | 7 мс | 1/1 ✓ |

### 16 — POST Same Bank /test/users/{externalUserId}/transactions — ✅ PASS

Запросов: 5 · Проверок: 7 · упало проверок: 0 · 930 мс

| # | Запрос | Метод | Endpoint | Код | Время | Проверки |
|---:|---|---|---|---|---:|---|
| 1 | 01 — Добавить операцию | `POST` | `http://localhost:8081/test/users/ext-user-1/transactions` | 200 OK | 64 мс | 1/1 ✓ |
| 2 | 02 — Повторная отправка того же payload | `POST` | `http://localhost:8081/test/users/ext-user-1/transactions` | 200 OK | 5 мс | 1/1 ✓ |
| 3 | 03 — Upsert с тем же id и другой суммой | `GET` | `http://localhost:8081/v1/users/ext-user-1/transactions?month=2026-12&limit=200` | 200 OK | 5 мс | 2/2 ✓ |
| 4 | 03 — Upsert с тем же id и другой суммой | `GET` | `http://localhost:8081/v1/users/ext-user-1/transactions?month=2026-12&limit=200` | 200 OK | 5 мс | 2/2 ✓ |
| 5 | 04 — Без service token | `POST` | `http://localhost:8081/test/users/ext-user-1/transactions` | 401 Unauthorized | 3 мс | 1/1 ✓ |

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

