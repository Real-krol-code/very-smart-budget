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

import java.time.YearMonth;

import static io.gatling.javaapi.core.CoreDsl.StringBody;
import static io.gatling.javaapi.core.CoreDsl.doIf;
import static io.gatling.javaapi.core.CoreDsl.jsonPath;
import static io.gatling.javaapi.core.CoreDsl.scenario;
import static io.gatling.javaapi.http.HttpDsl.http;
import static io.gatling.javaapi.http.HttpDsl.status;

/**
 * Transactions read workload. Covered routes:
 * GET /v1/transactions, GET /v1/transactions/{transactionId}.
 *
 * <p>Contract verified against TransactionController and TransactionDtos:
 * query params {@code month=YYYY-MM, cursor, limit=1..100};
 * response {@code {items, nextCursor}} where an item is an Operation
 * (amountMinor, direction, category object, version). The detail request needs an
 * existing transaction: PERF_TRANSACTION_ID, or the first item of the month
 * page. If the month is empty the detail step is skipped (and the report shows
 * it) instead of inventing an id.</p>
 */
public class TransactionSimulation extends Simulation {

    public TransactionSimulation() {
        PerfSettings settings = PerfSettings.current();
        String month = settings.month();
        String previousMonth = YearMonth.parse(month).minusMonths(1).toString();
        int limit = settings.transactionLimit();
        String configuredTransactionId = blankToEmpty(settings.transactionId());

        HttpRequestActionBuilder firstPage = authorized(http("GET /v1/transactions — month filter")
                .get("/v1/transactions")
                .queryParam("month", month)
                .queryParam("limit", limit))
                .check(status().is(200))
                .check(jsonPath("$.items").ofList().exists())
                .check(jsonPath("$.nextCursor").ofString().optional().saveAs("nextCursor"))
                .check(jsonPath("$.items[0].id").ofString().optional().saveAs("firstTransactionId"));

        ChainBuilder nextPage = doIf(session -> hasText(session.getString("nextCursor")))
                .then(authorized(http("GET /v1/transactions — next page")
                        .get("/v1/transactions")
                        .queryParam("month", month)
                        .queryParam("limit", limit)
                        .queryParam("cursor", session -> session.getString("nextCursor")))
                        .check(status().is(200))
                        .check(jsonPath("$.items").ofList().exists())
                        .check(jsonPath("$.nextCursor").ofString().optional()));

        HttpRequestActionBuilder previousMonthPage = authorized(http("GET /v1/transactions — previous month filter")
                .get("/v1/transactions")
                .queryParam("month", previousMonth)
                .queryParam("limit", limit))
                .check(status().is(200))
                .check(jsonPath("$.items").ofList().exists());

        ChainBuilder detail = doIf(session -> hasText(session.getString("transactionId")))
                .then(authorized(http("GET /v1/transactions/{transactionId}")
                        .get(session -> "/v1/transactions/" + session.getString("transactionId")))
                        .check(status().is(200))
                        .check(jsonPath("$.id").ofString().is(session -> session.getString("transactionId")))
                        .check(jsonPath("$.occurredAt").ofString().notNull())
                        .check(jsonPath("$.version").ofLong().gt(0L)));

        ScenarioBuilder scenario = scenario("Transactions — list, pagination, detail")
                .feed(PerfFeeders.usersCircular())
                .exec(session -> session
                .set("transactionId", configuredTransactionId))
                .exec(PerfSteps.login())
                .exec(firstPage)
                .exec(session -> session.set("transactionId",
                        prefer(session.getString("transactionId"), session.getString("firstTransactionId"))))
                .exec(nextPage)
                .exec(previousMonthPage)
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

    private static String prefer(String preferred, String discovered) {
        return hasText(preferred) ? preferred : blankToEmpty(discovered);
    }

    private static String blankToEmpty(String value) {
        return value == null ? "" : value;
    }
}
