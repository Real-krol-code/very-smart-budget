# Отчёт JaCoCo

> **Дата:** 22.12.2026 · **Ветка:** `feature/registration-test` · **Команды:** `./gradlew clean test`, `./gradlew :backend:integrationTest`, `./gradlew build`, `./gradlew jacocoAggregateUnitReport jacocoAggregateIntegrationReport`
> Артефакты: `backend/build/reports/jacoco/{unit,integration,combined}/`, `same-bank/build/reports/jacoco/{unit,combined}/`, `same-notification/build/reports/jacoco/{unit,combined}/`, `build/reports/jacoco/aggregate/{unit,integration,combined}/` (HTML + XML).

## Combined (unit + integration) — целевые 100%

| Модуль | Instructions | Branches | Lines | Methods | Classes |
|---|---:|---:|---:|---:|---:|
| backend | 100% (8335/8335) | 100% (578/578) | 100% (1581/1581) | 100% (379/379) | 100% (111/111) |
| same-bank | 100% (944/944) | 100% (90/90) | 100% (156/156) | 100% (35/35) | 100% (11/11) |
| same-notification | 100% (156/156) | 100% (12/12) | 100% (25/25) | 100% (9/9) | 100% (5/5) |
| **Общий результат** | **100% (9435/9435)** | **100% (680/680)** | **100% (1762/1762)** | **100% (423/423)** | **100% (127/127)** |

## Unit-only

| Модуль | Instructions | Branches | Lines | Methods | Classes |
|---|---:|---:|---:|---:|---:|
| backend | 49.99% (4167/8335) | 72.15% (417/578) | 53.45% (845/1581) | 48.28% (183/379) | 69.37% (77/111) |
| same-bank | 100% (944/944) | 100% (90/90) | 100% (156/156) | 100% (35/35) | 100% (11/11) |
| same-notification | 100% (156/156) | 100% (12/12) | 100% (25/25) | 100% (9/9) | 100% (5/5) |
| **Общий результат** | **55.82% (5267/9435)** | **76.32% (519/680)** | **58.23% (1026/1762)** | **53.66% (227/423)** | **73.23% (93/127)** |

## Integration-only

| Модуль | Instructions | Branches | Lines | Methods | Classes |
|---|---:|---:|---:|---:|---:|
| backend | 89.05% (7422/8335) | 68.69% (397/578) | 87.48% (1383/1581) | 94.46% (358/379) | 98.20% (109/111) |
| same-bank | N/A — нет БД/integration-тестов | — | — | — | — |
| same-notification | N/A — нет БД/integration-тестов | — | — | — | — |
| **Общий результат (backend integration против всех production-классов)** | **78.66% (7422/9435)** | **58.38% (397/680)** | **78.49% (1383/1762)** | **84.63% (358/423)** | **85.83% (109/127)** |

**100% достигается только Combined-отчётом.** Unit-only и Integration-only отдельно 100% не являются; это ожидаемо, поскольку integration-тесты проверяют реальные SQL/транзакционные ветви, а unit-тесты — защитные ветви и граничные значения.

## Покрытие логики регистрации и аутентификации (Combined)

| Класс | Lines | Branches | Methods |
|---|---:|---:|---:|
| `auth/application/AuthService` | 100% (51/51) | 100% (36/36) | 100% (6/6) |
| `auth/application/LoginRateLimiter` | 100% (28/28) | 100% (4/4) | 100% (11/11) |
| `auth/application/SlidingWindowRateLimiter` | 100% (53/53) | 100% (22/22) | 100% (8/8) |
| `auth/security/ClientIpResolver` | 100% (51/51) | 100% (42/42) | 100% (6/6) |
| `auth/security/JwtAuthenticationFilter` | 100% | 100% | 100% |
| `auth/api/AuthController` | 100% (22/22) | 100% (4/4) | 100% (4/4) |
| `auth/api/RegisterRequest` | 100% (5/5) | 100% (2/2) | 100% (3/3) |
| `auth/api/LoginRequest` / `LoginResponse` | 100% | — | 100% |
| `budget/CategoryRepository` | 100% (18/18) | 100% (2/2) | 100% (7/7) |

Порог `jacocoTestCoverageVerification` / `jacocoAggregateCoverageVerification` — 100% по INSTRUCTION, BRANCH, LINE, METHOD и CLASS, `failOnViolation=true`; в ветке порог пройден.

## Тесты

| Набор | Количество | Падений |
|---|---:|---:|
| backend unit (тег `integration` исключён) | 216 | 0 |
| backend integration (Testcontainers PostgreSQL 16) | 84 | 0 |
| same-bank unit/API | 36 | 0 |
| same-notification unit/API | 10 | 0 |
| performance-tests unit | 11 | 0 |
| **Итого по покрываемым Java-модулям** | **346** | **0** |
