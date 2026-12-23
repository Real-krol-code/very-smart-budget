package org.example.performance.support;

import io.gatling.javaapi.core.Assertion;

import static io.gatling.javaapi.core.CoreDsl.global;

public final class PerfAssertions {

    private PerfAssertions() {
    }

    /**
     * Correctness gate only: it checks that unexpected request outcomes do not
     * exceed the configured percentage. No latency threshold is asserted here,
     * because the project has no approved SLO yet. Latency metrics are collected
     * in the HTML report and compared with a baseline separately.
     */
    public static Assertion[] failureGate() {
        return new Assertion[]{
                global().failedRequests().percent().lte(PerfSettings.current().maxFailedPercent())
        };
    }
}
