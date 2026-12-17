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
import static io.gatling.javaapi.http.HttpDsl.headerRegex;
import static io.gatling.javaapi.http.HttpDsl.http;
import static io.gatling.javaapi.http.HttpDsl.status;

/**
 * Authentication workload: POST /v1/auth/login, JWT validation, and reuse of
 * the token in GET /v1/auth/me. With constantConcurrentUsers the load profile
 * creates many simultaneous logins (BCrypt password verification is deliberate
 * CPU work).
 */
public class AuthSimulation extends Simulation {

    public AuthSimulation() {
        ScenarioBuilder scenario = scenario("Auth — login, JWT, token reuse")
                .feed(PerfFeeders.usersCircular())
                .exec(PerfSteps.login())
                .exec(http("GET /v1/auth/me")
                        .get("/v1/auth/me")
                        .header("Authorization", PerfHttp.bearer())
                        .check(status().is(200))
                        .check(headerRegex("Cache-Control", "(?i)no-store"))
                        .check(jsonPath("$.userId").ofString().notNull()))
                .exec(PerfSteps.thinkTime());

        setUp(LoadProfiles.readOnly(scenario)).assertions(PerfAssertions.failureGate());
    }
}
