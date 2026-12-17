package org.example.performance.support;

import io.gatling.javaapi.core.Session;
import io.gatling.javaapi.http.HttpProtocolBuilder;

import java.util.function.Function;

import static io.gatling.javaapi.http.HttpDsl.http;

public final class PerfHttp {

    private PerfHttp() {
    }

    public static HttpProtocolBuilder protocol() {
        return http.baseUrl(PerfSettings.current().baseUrl())
                .acceptHeader("application/json")
                .contentTypeHeader("application/json")
                .userAgentHeader("very-smart-budget-performance-tests/1.0 (Gatling)")
                .disableCaching()
                .disableWarmUp();
    }

    /** Authorization header that reuses the JWT obtained in the login step. */
    public static Function<Session, String> bearer() {
        return session -> "Bearer " + session.getString("accessToken");
    }
}
