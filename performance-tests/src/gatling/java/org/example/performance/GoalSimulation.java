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

/**
 * Bounded write workload for goals. Actual controller contract:
 * <ul>
 *   <li>POST /v1/goals — body name, description, targetAmount, currency,
 *       targetDate; no Idempotency-Key is required or read by the controller;</li>
 *   <li>POST /v1/goals/{goalId}/contributions — required Idempotency-Key header,
 *       body amount, note; first call 201, replay 200, same body required;</li>
 *   <li>GET /v1/goals returns {items, nextCursor}; GET /v1/goals/{goalId} returns GoalView.</li>
 * </ul>
 * Every virtual user owns a separate account and a separate goal. At the end
 * the scenario checks that two parallel contributions with the same key were
 * applied exactly once (savedAmount = 10 + 5 + 7 = 22).
 */
public class GoalSimulation extends Simulation {

    public GoalSimulation() {
        PerfSettings settings = PerfSettings.current();
        int pageLimit = settings.pageLimit();
        String targetDate = settings.futureDate();

        HttpRequestActionBuilder createGoal = authorized(http("POST /v1/goals")
                .post("/v1/goals")
                .body(StringBody(session -> "{\"name\":" + JsonBody.quote(session.getString("goalName"))
                        + ",\"description\":\"Gatling performance fixture\",\"targetAmount\":1000.00"
                        + ",\"currency\":\"RUB\",\"targetDate\":" + JsonBody.quote(targetDate) + "}"))
                .asJson())
                .check(status().is(201))
                .check(jsonPath("$.id").ofString().notNull().saveAs("goalId"))
                .check(jsonPath("$.name").ofString().is(session -> session.getString("goalName")))
                .check(jsonPath("$.status").ofString().is("ACTIVE"))
                .check(jsonPath("$.currency").ofString().is("RUB"))
                .check(jsonPath("$.achieved").ofBoolean().is(false))
                .check(jsonPath("$.savedAmount").ofDouble().is(0.0));

        HttpRequestActionBuilder listGoals = authorized(http("GET /v1/goals")
                .get("/v1/goals")
                .queryParam("limit", pageLimit))
                .check(status().is(200))
                .check(jsonPath("$.items").ofList().exists())
                .check(jsonPath("$.nextCursor").ofString().optional())
                .check(jsonPath("$.items[0].id").ofString().is(session -> session.getString("goalId")));

        HttpRequestActionBuilder getGoal = authorized(http("GET /v1/goals/{goalId}")
                .get(session -> "/v1/goals/" + session.getString("goalId")))
                .check(status().is(200))
                .check(jsonPath("$.id").ofString().is(session -> session.getString("goalId")))
                .check(jsonPath("$.status").ofString().is("ACTIVE"))
                .check(jsonPath("$.targetAmount").ofDouble().is(1000.0))
                .check(jsonPath("$.savedAmount").ofDouble().is(0.0));

        HttpRequestActionBuilder firstContribution = authorized(http("POST /v1/goals/{goalId}/contributions — first")
                .post(session -> "/v1/goals/" + session.getString("goalId") + "/contributions")
                .header("Idempotency-Key", session -> session.getString("firstContributionKey"))
                .body(StringBody(session -> contributionBody(10.0, "perf contribution")))
                .asJson())
                .check(status().is(201))
                .check(jsonPath("$.contribution.id").ofString().notNull().saveAs("firstContributionId"))
                .check(jsonPath("$.contribution.amount").ofDouble().is(10.0))
                .check(jsonPath("$.goal.savedAmount").ofDouble().is(10.0));

        HttpRequestActionBuilder replayContribution = authorized(http("POST /v1/goals/{goalId}/contributions — idempotent replay")
                .post(session -> "/v1/goals/" + session.getString("goalId") + "/contributions")
                .header("Idempotency-Key", session -> session.getString("firstContributionKey"))
                .body(StringBody(session -> contributionBody(10.0, "perf contribution")))
                .asJson())
                .check(status().is(200))
                .check(jsonPath("$.contribution.id").ofString().is(session -> session.getString("firstContributionId")))
                .check(jsonPath("$.goal.savedAmount").ofDouble().is(10.0));

        HttpRequestActionBuilder secondContribution = authorized(http("POST /v1/goals/{goalId}/contributions — second key")
                .post(session -> "/v1/goals/" + session.getString("goalId") + "/contributions")
                .header("Idempotency-Key", session -> session.getString("secondContributionKey"))
                .body(StringBody(session -> contributionBody(5.0, "perf contribution 2")))
                .asJson())
                .check(status().is(201))
                .check(jsonPath("$.goal.savedAmount").ofDouble().is(15.0));

        HttpRequestActionBuilder parallelContribution1 = authorized(
                http("POST /v1/goals/{goalId}/contributions — parallel same key #1")
                        .post(session -> "/v1/goals/" + session.getString("goalId") + "/contributions")
                        .header("Idempotency-Key", session -> session.getString("parallelContributionKey"))
                        .body(StringBody(session -> contributionBody(7.0, "perf parallel contribution")))
                        .asJson())
                .check(status().in(200, 201))
                .check(jsonPath("$.goal.savedAmount").ofDouble().is(22.0));

        HttpRequestActionBuilder parallelContribution2 = authorized(
                http("POST /v1/goals/{goalId}/contributions — parallel same key #2")
                        .post(session -> "/v1/goals/" + session.getString("goalId") + "/contributions")
                        .header("Idempotency-Key", session -> session.getString("parallelContributionKey"))
                        .body(StringBody(session -> contributionBody(7.0, "perf parallel contribution")))
                        .asJson())
                .check(status().in(200, 201))
                .check(jsonPath("$.goal.savedAmount").ofDouble().is(22.0));

        HttpRequestActionBuilder verifyFinalState = authorized(http("GET /v1/goals/{goalId} — verify idempotent total")
                .get(session -> "/v1/goals/" + session.getString("goalId")))
                .check(status().is(200))
                .check(jsonPath("$.savedAmount").ofDouble().is(22.0))
                .check(jsonPath("$.status").ofString().is("ACTIVE"));

        ScenarioBuilder scenario = scenario("Goals — create, read, idempotent contributions, parallel race")
                .feed(PerfFeeders.usersOnce())
                .exec(session -> session
                        .set("goalName", "perf-goal-" + PerfIds.runId() + "-vu" + session.userId())
                        .set("firstContributionKey", PerfIds.next("goal-contrib-a"))
                        .set("secondContributionKey", PerfIds.next("goal-contrib-b"))
                        .set("parallelContributionKey", PerfIds.next("goal-contrib-race")))
                .exec(PerfSteps.login())
                .exec(createGoal)
                .exec(getGoal)
                .exec(firstContribution)
                .exec(replayContribution)
                .exec(secondContribution)
                .exec(httpConcurrentRequests(parallelContribution1, parallelContribution2))
                .exec(verifyFinalState)
                .exec(listGoals);

        setUp(LoadProfiles.boundedWrites(scenario)).assertions(PerfAssertions.failureGate());
    }

    private static HttpRequestActionBuilder authorized(HttpRequestActionBuilder request) {
        return request.header("Authorization", PerfHttp.bearer());
    }

    private static String contributionBody(double amount, String note) {
        return "{\"amount\":" + amount + ",\"note\":" + JsonBody.quote(note) + "}";
    }
}
