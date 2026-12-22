# Отчёт JaCoCo

> **Дата:** 21.12.2026 · **Ветка:** `develop` · **Команда:** `./gradlew clean coverage :performance-tests:test :performance-tests:gatlingClasses`
> Артефакты: `backend/build/reports/jacoco/{unit,integration,combined}/`, `same-bank/build/reports/jacoco/{unit,combined}/`, `same-notification/build/reports/jacoco/{unit,combined}/`, `build/reports/jacoco/aggregate/{unit,integration,combined}/` (HTML + XML).

## Combined (unit + integration) — целевые 100%

| Модуль | Instructions | Branches | Lines | Methods | Classes |
|---|---:|---:|---:|---:|---:|
| backend | 100% (7772/7772) | 100% (504/504) | 100% (1449/1449) | 100% (351/351) | 100% (108/108) |
| same-bank | 100% (944/944) | 100% (90/90) | 100% (156/156) | 100% (35/35) | 100% (11/11) |
| same-notification | 100% (156/156) | 100% (12/12) | 100% (25/25) | 100% (9/9) | 100% (5/5) |
| **Общий результат** | **100% (8872/8872)** | **100% (606/606)** | **100% (1630/1630)** | **100% (395/395)** | **100% (124/124)** |


## Unit-only

| Модуль | Instructions | Branches | Lines | Methods | Classes |
|---|---:|---:|---:|---:|---:|
| backend | 46.68% (3628/7772) | 68.06% (343/504) | 49.48% (717/1449) | 44.73% (157/351) | 68.52% (74/108) |
| same-bank | 100% (944/944) | 100% (90/90) | 100% (156/156) | 100% (35/35) | 100% (11/11) |
| same-notification | 100% (156/156) | 100% (12/12) | 100% (25/25) | 100% (9/9) | 100% (5/5) |
| **Общий результат** | **53.29% (4728/8872)** | **73.43% (445/606)** | **55.09% (898/1630)** | **50.89% (201/395)** | **72.58% (90/124)** |



## Integration-only

| Модуль | Instructions | Branches | Lines | Methods | Classes |
|---|---:|---:|---:|---:|---:|
| backend | 90.95% (7069/7772) | 72.42% (365/504) | 89.99% (1304/1449) | 95.73% (336/351) | 98.15% (106/108) |
| same-bank | N/A — нет БД/integration-тестов | — | — | — | — |
| same-notification | N/A — нет БД/integration-тестов | — | — | — | — |
| **Общий результат (backend integration против всех production-классов)** | **79.68% (7069/8872)** | **60.23% (365/606)** | **80.00% (1304/1630)** | **85.06% (336/395)** | **85.48% (106/124)** |

