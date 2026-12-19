package org.example.performance.support;

import io.gatling.javaapi.core.FeederBuilder;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static io.gatling.javaapi.core.CoreDsl.listFeeder;

public final class PerfFeeders {

    private PerfFeeders() {
    }

    /**
     * Read-only scenarios may reuse the same test account across sessions, so
     * the in-memory feeder is circular. It never exposes credentials in logs.
     */
    public static FeederBuilder<Object> usersCircular() {
        return listFeeder(records()).circular();
    }

    /**
     * Write scenarios consume one distinct account per virtual user. The count
     * and uniqueness of the first PERF_USERS rows were validated at startup.
     */
    public static FeederBuilder<Object> usersOnce() {
        return listFeeder(records());
    }

    private static List<Map<String, Object>> records() {
        List<Map<String, Object>> result = new ArrayList<>();
        for (PerfSettings.Credential credential : PerfSettings.current().credentials()) {
            Map<String, Object> record = new LinkedHashMap<>();
            record.put("login", credential.login());
            record.put("password", credential.password());
            result.add(record);
        }
        return result;
    }
}
