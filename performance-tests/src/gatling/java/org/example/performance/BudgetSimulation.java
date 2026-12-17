package org.example.performance;

import io.gatling.javaapi.core.ScenarioBuilder;
import io.gatling.javaapi.core.Session;
import io.gatling.javaapi.core.Simulation;
import io.gatling.javaapi.http.HttpRequestActionBuilder;
import org.example.performance.support.JsonBody;
import org.example.performance.support.LoadProfiles;
import org.example.performance.support.PerfAssertions;
import org.example.performance.support.PerfFeeders;
import org.example.performance.support.PerfHttp;
import org.example.performance.support.PerfIds;
import org.example.performance.support.PerfSettings;
import org.example.performance.support.PerfSteps;

import static io.gatling.javaapi.core.CoreDsl.StringBody;
import static io.gatling.javaapi.core.CoreDsl.jsonPath;
import static io.gatling.javaapi.core.CoreDsl.scenario;
import static io.gatling.javaapi.http.HttpDsl.http;
import static io.gatling.javaapi.http.HttpDsl.httpConcurrentRequests;
import static io.gatling.javaapi.http.HttpDsl.status;

import java.util.List;

/**
 * Bounded write workload for budgets. Actual controller contract:
 * POST /v1/budgets (body month, plannedIncomeMinor, allocations[{categoryId,
 * shareBasisPoints}], required Idempotency-Key header),
 * GET /v1/budgets/{budgetId}, PUT /v1/budgets/{budgetId} (body version,
 * plannedIncomeMinor, allocations[{categoryId, shareBasisPoints}])).
 *
 * <p>One budget per user/month is a database invariant, so each virtual user
 * gets a distinct account and creates the budget for PERF_CURRENT_MONTH once.
 * The scenario verifies idempotent creation, optimistic locking under parallel
 * PUTs with the same version (exactly one must win, final version 3), and a
 * clean test database is required before a rerun.</p>
 */
public class BudgetSimulation extends Simulation {

    private static final long PLANNED_INCOME_MINOR = 10_000_000L;
    private static final long UPDATED_INCOME_MINOR = 12_000_000L;
    private static final long CONCURRENT_INCOME_MINOR = 13_000_000L;

    public BudgetSimulation() {
        PerfSettings settings = PerfSettings.current();
        String month = settings.currentMonth();
        int concurrentUpdates = settings.budgetConcurrentUpdates();

        HttpRequestActionBuilder createBudget = authorized(http("POST /v1/budgets — create")
                .post("/v1/budgets")
                .header("Idempotency-Key", session -> session.getString("budgetCreateKey"))
                .body(StringBody(session -> createBudgetBody(session, month)))
                .asJson())
                .check(status().is(201))
                .check(jsonPath("$.id").ofString().notNull().saveAs("budgetId"))
                .check(jsonPath("$.month").ofString().is(month))
                .check(jsonPath("$.version").ofLong().is(1L))
                .check(jsonPath("$.currency").ofString().is("RUB"))
                .check(jsonPath("$.plannedIncomeMinor").ofLong().is(PLANNED_INCOME_MINOR))
                .check(jsonPath("$.allocations").ofList().exists());

        HttpRequestActionBuilder replayCreate = authorized(http("POST /v1/budgets — idempotent replay")
                .post("/v1/budgets")
                .header("Idempotency-Key", session -> session.getString("budgetCreateKey"))
                .body(StringBody(session -> createBudgetBody(session, month)))
                .asJson())
                .check(status().is(201))
                .check(jsonPath("$.id").ofString().is(session -> session.getString("budgetId")))
                .check(jsonPath("$.version").ofLong().is(1L));

        HttpRequestActionBuilder readBudget = authorized(http("GET /v1/budgets/{budgetId}")
                .get(session -> "/v1/budgets/" + session.getString("budgetId")))
                .check(status().is(200))
                .check(jsonPath("$.id").ofString().is(session -> session.getString("budgetId")))
                .check(jsonPath("$.version").ofLong().is(1L))
                .check(jsonPath("$.month").ofString().is(month));

        HttpRequestActionBuilder updateBudget = authorized(http("PUT /v1/budgets/{budgetId} — update v1 to v2")
                .put(session -> "/v1/budgets/" + session.getString("budgetId"))
                .body(StringBody(session -> updateBudgetBody(session, 1L, UPDATED_INCOME_MINOR)))
                .asJson())
                .check(status().is(200))
                .check(jsonPath("$.version").ofLong().is(2L))
                .check(jsonPath("$.plannedIncomeMinor").ofLong().is(UPDATED_INCOME_MINOR));

        HttpRequestActionBuilder[] parallelUpdates = new HttpRequestActionBuilder[concurrentUpdates];
        for (int i = 0; i < concurrentUpdates; i++) {
            parallelUpdates[i] = authorized(http("PUT /v1/budgets/{budgetId} — parallel update v2 #" + (i + 1))
                    .put(session -> "/v1/budgets/" + session.getString("budgetId"))
                    .body(StringBody(session -> updateBudgetBody(session, 2L, CONCURRENT_INCOME_MINOR)))
                    .asJson())
                    .check(status().in(200, 409));
        }

        HttpRequestActionBuilder verifyConcurrentOutcome = authorized(
                http("GET /v1/budgets/{budgetId} — verify exactly one update won")
                        .get(session -> "/v1/budgets/" + session.getString("budgetId")))
                .check(status().is(200))
                .check(jsonPath("$.version").ofLong().is(3L))
                .check(jsonPath("$.plannedIncomeMinor").ofLong().is(CONCURRENT_INCOME_MINOR));

        ScenarioBuilder scenario = scenario("Budgets — create, update, idempotency, optimistic locking")
                .feed(PerfFeeders.usersOnce())
                .exec(session -> session
                        .set("budgetMonth", month)
                        .set("budgetCreateKey", PerfIds.next("budget-create")))
                .exec(PerfSteps.login())
                .exec(authorized(http("GET /v1/categories — resolve allocation category")
                        .get("/v1/categories"))
                        .check(status().is(200))
                        .check(jsonPath("$").ofList().exists())
                        .check(jsonPath("$[0].id").ofString().exists().saveAs("categoryId")))
                .exec(createBudget)
                .exec(replayCreate)
                .exec(readBudget)
                .exec(updateBudget)
                .exec(httpConcurrentRequests(List.of(parallelUpdates)))
                .exec(verifyConcurrentOutcome);

        setUp(LoadProfiles.boundedWrites(scenario)).assertions(PerfAssertions.failureGate());
    }

    private static HttpRequestActionBuilder authorized(HttpRequestActionBuilder request) {
        return request.header("Authorization", PerfHttp.bearer());
    }

    private static String createBudgetBody(Session session, String month) {
        return "{\"month\":" + JsonBody.quote(month)
                + ",\"plannedIncomeMinor\":" + PLANNED_INCOME_MINOR
                + ",\"allocations\":[" + allocation(session) + "]}";
    }

    private static String updateBudgetBody(Session session, long version, long incomeMinor) {
        return "{\"version\":" + version
                + ",\"plannedIncomeMinor\":" + incomeMinor
                + ",\"allocations\":[" + allocation(session) + "]}";
    }

    private static String allocation(Session session) {
        return "{\"categoryId\":" + JsonBody.quote(session.getString("categoryId"))
                + ",\"shareBasisPoints\":10000}";
    }
}
