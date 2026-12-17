package org.example.performance;

import io.gatling.javaapi.core.ChainBuilder;
import io.gatling.javaapi.core.ScenarioBuilder;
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
 * Notifications read workload: GET /v1/notifications (limit 1..100, cursor,
 * response {items, nextCursor}) and GET /v1/notifications/{notificationId}.
 * The detail request is executed only when PERF_NOTIFICATION_ID is supplied or
 * the first page returned an item; an empty notification centre is valid data.
 */
public class NotificationSimulation extends Simulation {

    public NotificationSimulation() {
        PerfSettings settings = PerfSettings.current();
        int limit = settings.pageLimit();
        String configuredNotificationId = settings.notificationId() == null
                ? "" : settings.notificationId();

        HttpRequestActionBuilder firstPage = authorized(http("GET /v1/notifications")
                .get("/v1/notifications")
                .queryParam("limit", limit))
                .check(status().is(200))
                .check(jsonPath("$.items").ofList().exists())
                .check(jsonPath("$.nextCursor").ofString().optional().saveAs("nextCursor"))
                .check(jsonPath("$.items[0].id").ofString().optional().saveAs("firstNotificationId"));

        ChainBuilder nextPage = doIf(session -> hasText(session.getString("nextCursor")))
                .then(authorized(http("GET /v1/notifications — next page")
                        .get("/v1/notifications")
                        .queryParam("limit", limit)
                        .queryParam("cursor", session -> session.getString("nextCursor")))
                        .check(status().is(200))
                        .check(jsonPath("$.items").ofList().exists())
                        .check(jsonPath("$.nextCursor").ofString().optional()));

        ChainBuilder detail = doIf(session -> hasText(session.getString("notificationId")))
                .then(authorized(http("GET /v1/notifications/{notificationId}")
                        .get(session -> "/v1/notifications/" + session.getString("notificationId")))
                        .check(status().is(200))
                        .check(jsonPath("$.id").ofString()
                                .is(session -> session.getString("notificationId")))
                        .check(jsonPath("$.type").ofString().notNull())
                        .check(jsonPath("$.month").ofString().notNull())
                        .check(jsonPath("$.category").ofObject().exists())
                        .check(jsonPath("$.spentMinor").ofLong().gte(0L))
                        .check(jsonPath("$.limitMinor").ofLong().gte(0L))
                        .check(jsonPath("$.objectUrl").ofString().optional()));

        ScenarioBuilder scenario = scenario("Notifications — list, pagination, detail")
                .feed(PerfFeeders.usersCircular())
                .exec(session -> session.set("notificationId", configuredNotificationId))
                .exec(PerfSteps.login())
                .exec(firstPage)
                .exec(session -> session.set("notificationId",
                        hasText(session.getString("notificationId"))
                                ? session.getString("notificationId")
                                : blankToEmpty(session.getString("firstNotificationId"))))
                .exec(nextPage)
                .exec(detail)
                .exec(PerfSteps.thinkTime());

        setUp(LoadProfiles.readOnly(scenario)).assertions(PerfAssertions.failureGate());
    }

    private static HttpRequestActionBuilder authorized(HttpRequestActionBuilder request) {
        return request.header("Authorization", PerfHttp.bearer());
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private static String blankToEmpty(String value) {
        return value == null ? "" : value;
    }
}
