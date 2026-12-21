package org.example.performance.support;

import io.gatling.javaapi.core.ChainBuilder;
import io.gatling.javaapi.core.Session;
import io.gatling.javaapi.http.HttpRequestActionBuilder;

import static io.gatling.javaapi.core.CoreDsl.StringBody;
import static io.gatling.javaapi.core.CoreDsl.jsonPath;
import static io.gatling.javaapi.core.CoreDsl.pause;
import static io.gatling.javaapi.http.HttpDsl.headerRegex;
import static io.gatling.javaapi.http.HttpDsl.http;
import static io.gatling.javaapi.http.HttpDsl.status;

public final class PerfSteps {

    private PerfSteps() {
    }

    /**
     * POST /v1/auth/login with the current contract:
     * body {"login","password"} -> {"accessToken","tokenType","expiresInSeconds"}.
     * The JWT is kept in the session only; it is never printed.
     */
    public static HttpRequestActionBuilder login() {
        return http("POST /v1/auth/login")
                .post("/v1/auth/login")
                // Each virtual user behaves like a separate client IP. Without
                // this, the real per-IP login limiter would turn the load test
                // into a 429 benchmark instead of measuring the application.
                .header("X-Forwarded-For", session -> forwardedFor(session.userId()))
                .body(StringBody(session -> JsonBody.go(loginBody(session))))
                .asJson()
                .check(status().is(200))
                .check(headerRegex("Cache-Control", "(?i)no-store"))
                .check(jsonPath("$.accessToken").ofString().notNull().saveAs("accessToken"))
                .check(jsonPath("$.tokenType").ofString().is("Bearer"))
                .check(jsonPath("$.expiresInSeconds").ofInt().gt(0));
    }

    public static ChainBuilder thinkTime() {
        return pause(PerfSettings.current().thinkTimeMs());
    }

    /** Adds the stored JWT to any request builder. */
    public static HttpRequestActionBuilder authorized(HttpRequestActionBuilder request) {
        return request.header("Authorization", PerfHttp.bearer());
    }

    private static String loginBody(Session session) {
        String login = session.getString("login");
        String password = session.getString("password");
        return "{\"login\":" + JsonBody.quote(login) + ",\"password\":" + JsonBody.quote(password) + "}";
    }

    static String forwardedFor(long userId) {
        long value = userId + 1;
        return "198.18." + ((value / 254) % 254 + 1) + "." + (value % 254 + 1);
    }
}
