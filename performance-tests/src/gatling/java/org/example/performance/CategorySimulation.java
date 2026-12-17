package org.example.performance;

import io.gatling.javaapi.core.ScenarioBuilder;
import io.gatling.javaapi.core.Simulation;
import org.example.performance.support.LoadProfiles;
import org.example.performance.support.PerfAssertions;
import org.example.performance.support.PerfFeeders;
import org.example.performance.support.PerfHttp;
import org.example.performance.support.PerfSteps;

import static io.gatling.javaapi.core.CoreDsl.jsonPath;
import static io.gatling.javaapi.core.CoreDsl.scenario;
import static io.gatling.javaapi.http.HttpDsl.http;
import static io.gatling.javaapi.http.HttpDsl.status;

/** Read-only load on GET /v1/categories (expense categories of the user). */
public class CategorySimulation extends Simulation {

    public CategorySimulation() {
        ScenarioBuilder scenario = scenario("Categories — list expense categories")
                .feed(PerfFeeders.usersCircular())
                .exec(PerfSteps.login())
                .exec(http("GET /v1/categories")
                        .get("/v1/categories")
                        .header("Authorization", PerfHttp.bearer())
                        .check(status().is(200))
                        .check(jsonPath("$").ofList().exists())
                        .check(jsonPath("$[0].id").ofString().optional())
                        .check(jsonPath("$[0].name").ofString().optional()))
                .exec(PerfSteps.thinkTime());

        setUp(LoadProfiles.readOnly(scenario)).assertions(PerfAssertions.failureGate());
    }
}
