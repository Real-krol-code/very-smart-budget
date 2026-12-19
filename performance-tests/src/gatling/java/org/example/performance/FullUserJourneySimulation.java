package org.example.performance;

import io.gatling.javaapi.core.ChainBuilder;
import io.gatling.javaapi.core.ScenarioBuilder;
import io.gatling.javaapi.core.Session;
import io.gatling.javaapi.core.Simulation;
import io.gatling.javaapi.http.HttpRequestActionBuilder;
import org.example.performance.support.LoadProfiles;
import org.example.performance.support.PerfAssertions;
import org.example.performance.support.PerfFeeders;
import org.example.performance.support.PerfHttp;
import org.example.performance.support.PerfSettings;
import org.example.performance.support.PerfSteps;

import static io.gatling.javaapi.core.CoreDsl.doIf;
import static io.gatling.javaapi.core.CoreDsl.jsonPath;
import static io.gatling.javaapi.core.CoreDsl.scenario;
import static io.gatling.javaapi.http.HttpDsl.http;
import static io.gatling.javaapi.http.HttpDsl.status;

/**
 * Typical read-only user journey:
 * login → categories → transactions → budget → goals → dashboard → notifications.
 *
 * <p>There is no "list budgets" or "get budget by month" endpoint: the only
 * budget route is GET /v1/budgets/{budgetId}. The journey therefore uses
 * PERF_BUDGET_ID when supplied, otherwise it discovers the current-month budget
 * id from GET /v1/dashboard (budget is nullable) and then reads the real budget
 * resource. Goal and notification detail ids are discovered from their list
 * responses or taken from PERF_GOAL_ID / PERF_NOTIFICATION_ID. Missing
 * optional data (no budget, no goals, no notifications, no transactions)
 * skips only the dependent detail request; the rest of the journey runs.</p>
 */
public class FullUserJourneySimulation extends Simulation {

    public FullUserJourneySimulation() {
        PerfSettings settings = PerfSettings.current();
        String month = settings.month();
        int transactionLimit = settings.transactionLimit();
        int pageLimit = settings.pageLimit();

        HttpRequestActionBuilder transactionPage = authorized(
                http("Journey: GET /v1/transactions")
                        .get("/v1/transactions")
                        .queryParam("month", month)
                        .queryParam("limit", transactionLimit))
                .check(status().is(200))
                .check(jsonPath("$.items").ofList().exists())
                .check(jsonPath("$.limit").ofInt().is(transactionLimit))
                .check(jsonPath("$.items[0].id").ofString().optional().saveAs("firstTransactionId"));

        ChainBuilder transactionDetail = doIf(session -> hasText(session.getString("transactionId")))
                .then(authorized(http("Journey: GET /v1/transactions/{transactionId}")
                        .get(session -> "/v1/transactions/" + session.getString("transactionId")))
                        .check(status().is(200))
                        .check(jsonPath("$.id").ofString().is(session -> session.getString("transactionId"))));

        ChainBuilder discoverBudget = doIf(session -> !hasText(session.getString("budgetId")))
                .then(authorized(http("Journey: GET /v1/dashboard — discover budget id")
                        .get("/v1/dashboard")
                        .queryParam("month", month))
                        .check(status().is(200))
                        .check(jsonPath("$.month").ofString().is(month))
                        .check(jsonPath("$.budget.id").ofString().optional().saveAs("discoveredBudgetId")));

        ChainBuilder budgetDetail = doIf(session -> hasText(session.getString("budgetId")))
                .then(authorized(http("Journey: GET /v1/budgets/{budgetId}")
                        .get(session -> "/v1/budgets/" + session.getString("budgetId")))
                        .check(status().is(200))
                        .check(jsonPath("$.id").ofString().is(session -> session.getString("budgetId")))
                        .check(jsonPath("$.month").ofString().notNull())
                        .check(jsonPath("$.plannedIncomeMinor").ofLong().gt(0L))
                        .check(jsonPath("$.allocations").ofList().exists()));

        HttpRequestActionBuilder goalsList = authorized(http("Journey: GET /v1/goals")
                .get("/v1/goals")
                .queryParam("limit", pageLimit))
                .check(status().is(200))
                .check(jsonPath("$.items").ofList().exists())
                .check(jsonPath("$.nextCursor").ofString().optional())
                .check(jsonPath("$.items[0].id").ofString().optional().saveAs("discoveredGoalId"));

        ChainBuilder goalDetail = doIf(session -> hasText(session.getString("goalId")))
                .then(authorized(http("Journey: GET /v1/goals/{goalId}")
                        .get(session -> "/v1/goals/" + session.getString("goalId")))
                        .check(status().is(200))
                        .check(jsonPath("$.id").ofString().is(session -> session.getString("goalId")))
                        .check(jsonPath("$.status").ofString().notNull())
                        .check(jsonPath("$.savedAmount").ofDouble().gte(0.0))
                        .check(jsonPath("$.targetAmount").ofDouble().gt(0.0)));

        HttpRequestActionBuilder dashboard = authorized(http("Journey: GET /v1/dashboard")
                .get("/v1/dashboard")
                .queryParam("month", month))
                .check(status().is(200))
                .check(jsonPath("$.month").ofString().is(month))
                .check(jsonPath("$.currency").ofString().is("RUB"))
                .check(jsonPath("$.totalSpentMinor").ofLong().gte(0L))
                .check(jsonPath("$.uncategorizedSpentMinor").ofLong().gte(0L))
                .check(jsonPath("$.categories").ofList().exists())
                .check(jsonPath("$.topExpenses").ofList().exists())
                .check(jsonPath("$.budget").ofObject().optional());

        HttpRequestActionBuilder notifications = authorized(http("Journey: GET /v1/notifications")
                .get("/v1/notifications")
                .queryParam("limit", pageLimit))
                .check(status().is(200))
                .check(jsonPath("$.items").ofList().exists())
                .check(jsonPath("$.nextCursor").ofString().optional())
                .check(jsonPath("$.items[0].id").ofString().optional().saveAs("discoveredNotificationId"));

        ChainBuilder notificationDetail = doIf(session -> hasText(session.getString("notificationId")))
                .then(authorized(http("Journey: GET /v1/notifications/{notificationId}")
                        .get(session -> "/v1/notifications/" + session.getString("notificationId")))
                        .check(status().is(200))
                        .check(jsonPath("$.id").ofString()
                                .is(session -> session.getString("notificationId")))
                        .check(jsonPath("$.type").ofString().notNull())
                        .check(jsonPath("$.month").ofString().notNull()));

        ScenarioBuilder scenario = scenario("Full user journey — read-only")
                .feed(PerfFeeders.usersCircular())
                .exec(session -> session
                        .set("transactionId", blankToEmpty(settings.transactionId()))
                        .set("budgetId", blankToEmpty(settings.budgetId()))
                        .set("goalId", blankToEmpty(settings.goalId()))
                        .set("notificationId", blankToEmpty(settings.notificationId())))
                .exec(PerfSteps.login())
                // 1. Categories
                .exec(authorized(http("Journey: GET /v1/categories").get("/v1/categories"))
                        .check(status().is(200))
                        .check(jsonPath("$").ofList().exists()))
                // 2. Transactions: page and optional detail
                .exec(transactionPage)
                .exec(session -> session.set("transactionId",
                        prefer(session.getString("transactionId"), session.getString("firstTransactionId"))))
                .exec(transactionDetail)
                // 3. Budget: resolve id through dashboard when it was not supplied, then GET budget
                .exec(discoverBudget)
                .exec(session -> session.set("budgetId",
                        prefer(session.getString("budgetId"), session.getString("discoveredBudgetId"))))
                .exec(budgetDetail)
                // 4. Goals: list and optional detail
                .exec(goalsList)
                .exec(session -> session.set("goalId",
                        prefer(session.getString("goalId"), session.getString("discoveredGoalId"))))
                .exec(goalDetail)
                // 5. Dashboard
                .exec(dashboard)
                // 6. Notifications: list and optional detail
                .exec(notifications)
                .exec(session -> session.set("notificationId",
                        prefer(session.getString("notificationId"), session.getString("discoveredNotificationId"))))
                .exec(notificationDetail)
                .exec(PerfSteps.thinkTime());

        setUp(LoadProfiles.readOnly(scenario)).assertions(PerfAssertions.failureGate());
    }

    private static HttpRequestActionBuilder authorized(HttpRequestActionBuilder request) {
        return request.header("Authorization", PerfHttp.bearer());
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private static String prefer(String preferred, String discovered) {
        return hasText(preferred) ? preferred : blankToEmpty(discovered);
    }

    private static String blankToEmpty(String value) {
        return value == null ? "" : value;
    }
}
