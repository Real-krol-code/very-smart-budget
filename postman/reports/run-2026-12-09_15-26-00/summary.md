## Postman E2E (newman) — ❌ FAIL

**Окружение:** `Finance App — local` · **baseUrl:** `http://localhost:8080` · **Same Bank:** `http://localhost:8081`
**Коллекций:** 17 · **запросов:** 67 · **проверок:** 94 · **упало проверок:** 7 · **упало запросов:** 5 · **время:** 16.0 с

| № | Коллекция | Запросы | Проверки | Статус | Время |
|---:|---|---:|---:|---|---:|
| 00 | Health check (Backend + Same Bank) | 2 / 0 | 2 / 0 | ✅ PASS | 806 мс |
| 01 | POST /v1/auth/login | 4 / 0 | 7 / 0 | ✅ PASS | 1.6 с |
| 02 | GET /v1/auth/me | 4 / 0 | 5 / 0 | ✅ PASS | 869 мс |
| 03 | GET /v1/categories | 4 / 0 | 6 / 0 | ✅ PASS | 836 мс |
| 04 | POST /v1/goals | 4 / 1 | 3 / 0 | ❌ FAIL | 871 мс |
| 05 | GET /v1/goals | 4 / 0 | 7 / 0 | ✅ PASS | 860 мс |
| 06 | GET /v1/goals/{goalId} | 4 / 1 | 5 / 2 | ❌ FAIL | 859 мс |
| 07 | POST /v1/goals/{goalId}/contributions | 4 / 3 | 6 / 5 | ❌ FAIL | 843 мс |
| 08 | POST /v1/sync/bank-connections/{connectionId} | 4 / 0 | 7 / 0 | ✅ PASS | 1.5 с |
| 09 | GET /v1/transactions | 4 / 0 | 7 / 0 | ✅ PASS | 883 мс |
| 10 | GET /v1/transactions/{transactionId} | 4 / 0 | 5 / 0 | ✅ PASS | 834 мс |
| 11 | PUT /v1/transactions/{transactionId}/category | 4 / 0 | 5 / 0 | ✅ PASS | 881 мс |
| 12 | POST /v1/budgets | 4 / 0 | 6 / 0 | ✅ PASS | 869 мс |
| 13 | GET /v1/budgets/{budgetId} | 4 / 0 | 5 / 0 | ✅ PASS | 822 мс |
| 14 | PUT /v1/budgets/{budgetId} | 4 / 0 | 5 / 0 | ✅ PASS | 851 мс |
| 15 | GET Same Bank /v1/users/{externalUserId}/transactions | 4 / 0 | 6 / 0 | ✅ PASS | 882 мс |
| 16 | POST Same Bank /test/users/{externalUserId}/transactions | 5 / 0 | 7 / 0 | ✅ PASS | 899 мс |

### Упавшие проверки (9)

| Коллекция | Запрос | Проверка | Ошибка |
|---|---|---|---|
| 04 | 01 — Создать цель | request error | Identifier 'data' has already been declared |
| 06 | 01 — Получить созданную цель | HTTP 200 | expected response to have status code 200 but got 404 |
| 06 | 01 — Получить созданную цель | Requested goal returned | expected undefined to deeply equal '' |
| 07 | 01 — Малое пополнение | HTTP 201 | expected response to have status code 201 but got 400 |
| 07 | 01 — Малое пополнение | Contribution and updated goal returned | Cannot read properties of undefined (reading 'id') |
| 07 | 01 — Малое пополнение | request error | Cannot read properties of undefined (reading 'id') |
| 07 | 03 — Довести цель до выполнения | HTTP 201 | expected response to have status code 201 but got 400 |
| 07 | 03 — Довести цель до выполнения | Goal completed when target reached | Cannot read properties of undefined (reading 'achieved') |
| 07 | 04 — Пополнение завершённой цели | HTTP 409 | expected response to have status code 409 but got 400 |

> Полный отчёт: `report.html` в артефактах прогона. Перезапуск: `node postman/scripts/qa-run.mjs run --reset`.
