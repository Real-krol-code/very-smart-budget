package org.example.performance.support;

import io.gatling.javaapi.core.ClosedInjectionStep;
import io.gatling.javaapi.core.OpenInjectionStep;
import io.gatling.javaapi.core.PopulationBuilder;
import io.gatling.javaapi.core.ScenarioBuilder;

import java.util.ArrayList;
import java.util.List;

import static io.gatling.javaapi.core.CoreDsl.atOnceUsers;
import static io.gatling.javaapi.core.CoreDsl.constantConcurrentUsers;
import static io.gatling.javaapi.core.CoreDsl.rampConcurrentUsers;
import static io.gatling.javaapi.core.CoreDsl.rampUsers;

/**
 * Read-only simulations use a closed workload model: target is the number of
 * concurrently running virtual users. Write simulations use a bounded
 * one-pass open model so that the number of created records is predictable.
 */
public final class LoadProfiles {

    private LoadProfiles() {
    }

    public static PopulationBuilder readOnly(ScenarioBuilder scenario) {
        PerfSettings settings = PerfSettings.current();
        settings.validateTarget(false, false);
        int users = settings.users();
        List<ClosedInjectionStep> steps = new ArrayList<>();
        if (users > 1 && settings.rampSeconds() > 0) {
            steps.add(rampConcurrentUsers(1).to(users).during(settings.rampSeconds()));
        }
        steps.add(constantConcurrentUsers(users).during(settings.holdSeconds()));
        return scenario.injectClosed(steps).protocols(PerfHttp.protocol());
    }

    public static PopulationBuilder boundedWrites(ScenarioBuilder scenario) {
        PerfSettings settings = PerfSettings.current();
        settings.validateTarget(true, true);
        int users = settings.users();
        OpenInjectionStep injection;
        if (users <= 1 || settings.rampSeconds() <= 0) {
            injection = atOnceUsers(users);
        } else {
            injection = rampUsers(users).during(settings.rampSeconds());
        }
        return scenario.injectOpen(injection).protocols(PerfHttp.protocol());
    }
}
