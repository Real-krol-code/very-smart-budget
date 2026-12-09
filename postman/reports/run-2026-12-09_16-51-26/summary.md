## Postman E2E (newman) — ✅ PASS

**Окружение:** `Finance App — local` · **baseUrl:** `http://localhost:8080` · **Same Bank:** `http://localhost:8081`
**Ветка:** `feature/api-tests` · **commit:** `b433e29`
**Коллекций:** 17 · **запросов:** 66 · **проверок:** 94 · **упало проверок:** 0 · **упало запросов:** 0 · **время:** 15.5 с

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

> Полный отчёт: `report.html` в артефактах прогона. Перезапуск: `node postman/scripts/qa-run.mjs run --reset`.
