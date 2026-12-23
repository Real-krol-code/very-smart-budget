package org.example.performance;

import io.gatling.javaapi.core.ChainBuilder;
import io.gatling.javaapi.core.ScenarioBuilder;
import io.gatling.javaapi.core.Simulation;
import org.example.performance.support.LoadProfiles;
import org.example.performance.support.PerfAssertions;
import org.example.performance.support.PerfFeeders;
import org.example.performance.support.PerfHttp;
import org.example.performance.support.PerfSettings;
import org.example.performance.support.PerfSteps;

import java.util.List;

import static io.gatling.javaapi.core.CoreDsl.foreach;
import static io.gatling.javaapi.core.CoreDsl.jsonPath;
import static io.gatling.javaapi.core.CoreDsl.scenario;
import static io.gatling.javaapi.http.HttpDsl.http;
import static io.gatling.javaapi.http.HttpDsl.status;

/**
 * GET /v1/dashboard for several months (PERF_MONTHS, by default the configured
 * month and the month before it). The dashboard contract is the one declared
 * in DashboardController.Dashboard: month, currency, budget, totalSpentMinor,
 * uncategorizedSpentMinor, categories[], topExpenses[].
 */
public class DashboardSimulation extends Simulation {

    public DashboardSimulation() {
        PerfSettings settings = PerfSettings.current();
        List<String> months = settings.months();

        ChainBuilder dashboards = foreach(months, "month").on(
                http("GET /v1/dashboard?month=#{month}")
                        .get("/v1/dashboard")
                        .queryParam("month", session -> session.getString("month"))
                        .header("Authorization", PerfHttp.bearer())
                        .check(status().is(200))
                        .check(jsonPath("$.month").ofString().is(session -> session.getString("month")))
                        .check(jsonPath("$.currency").ofString().is("RUB"))
                        .check(jsonPath("$.totalSpentMinor").ofLong().gte(0L))
                        .check(jsonPath("$.uncategorizedSpentMinor").ofLong().gte(0L))
                        .check(jsonPath("$.categories").ofList().exists())
                        .check(jsonPath("$.topExpenses").ofList().exists())
                        .check(jsonPath("$.budget").ofObject().optional())
                        .check(jsonPath("$.budget.id").ofString().optional())
        );

        ScenarioBuilder scenario = scenario("Dashboard — several months under concurrency")
                .feed(PerfFeeders.usersCircular())
                .exec(PerfSteps.login())
                .exec(dashboards)
                .exec(PerfSteps.thinkTime());

        setUp(LoadProfiles.readOnly(scenario)).assertions(PerfAssertions.failureGate());
    }
}
