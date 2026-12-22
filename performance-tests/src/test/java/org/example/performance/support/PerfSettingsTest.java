package org.example.performance.support;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.LongStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PerfSettingsTest {

    @TempDir
    Path tempDir;

    @Test
    void smokePresetComesFromPropertiesAndCanBeOverridden() {
        PerfSettings smoke = new PerfSettings(Map.of());
        assertEquals(PerfSettings.Profile.SMOKE, smoke.profile());
        assertEquals(1, smoke.users());
        assertEquals(2, smoke.rampSeconds());
        assertEquals(8, smoke.holdSeconds());
        assertEquals(0, smoke.thinkTimeMs());
        assertEquals(0.0, smoke.maxFailedPercent());

        PerfSettings overridden = new PerfSettings(Map.of(
                "PERF_PROFILE", "normal",
                "PERF_USERS", "40",
                "PERF_RAMP_SECONDS", "15",
                "PERF_HOLD_SECONDS", "120",
                "PERF_THINK_TIME_MS", "50",
                "PERF_MAX_FAILED_PERCENT", "0.5"
        ));
        assertEquals(PerfSettings.Profile.NORMAL, overridden.profile());
        assertEquals(40, overridden.users());
        assertEquals(15, overridden.rampSeconds());
        assertEquals(120, overridden.holdSeconds());
        assertEquals(50, overridden.thinkTimeMs());
        assertEquals(0.5, overridden.maxFailedPercent());
    }

    @Test
    void profileDefaultsDifferByWorkloadModel() {
        assertEquals(25, new PerfSettings(Map.of("PERF_PROFILE", "normal")).users());
        assertEquals(100, new PerfSettings(Map.of("PERF_PROFILE", "stress")).users());
        assertEquals(1800, new PerfSettings(Map.of("PERF_PROFILE", "soak")).holdSeconds());
        assertTrue(PerfSettings.Profile.STRESS.heavy());
        assertTrue(PerfSettings.Profile.SOAK.heavy());
    }

    @Test
    void explicitLoadProfilesSelect25And100Users() {
        for (String name : List.of("load25", "normal", "25")) {
            PerfSettings profile = new PerfSettings(Map.of("PERF_PROFILE", name));
            assertEquals(PerfSettings.Profile.NORMAL, profile.profile());
            assertEquals(25, profile.users());
            assertEquals(30, profile.rampSeconds());
            assertEquals(180, profile.holdSeconds());
        }
        for (String name : List.of("load100", "stress", "100")) {
            PerfSettings profile = new PerfSettings(Map.of("PERF_PROFILE", name));
            assertEquals(PerfSettings.Profile.STRESS, profile.profile());
            assertEquals(100, profile.users());
            assertEquals(60, profile.rampSeconds());
            assertEquals(180, profile.holdSeconds());
            assertTrue(profile.profile().heavy());
        }
    }

    @Test
    void requestedHighScaleProfilesUseExactUserAndDurationBudgets() {
        Map<String, Integer> usersByProfile = Map.of(
                "load1000", 1000, "1000", 1000,
                "load5000", 5000, "5000", 5000,
                "load10000", 10000, "10000", 10000
        );
        for (Map.Entry<String, Integer> entry : usersByProfile.entrySet()) {
            PerfSettings profile = new PerfSettings(Map.of("PERF_PROFILE", entry.getKey()));
            assertEquals(entry.getValue(), profile.users(), entry.getKey());
            assertEquals(100, profile.thinkTimeMs(), entry.getKey());
            assertEquals(100.0, profile.maxFailedPercent(), entry.getKey());
            assertTrue(profile.profile().heavy(), entry.getKey());
        }
        assertProfileDuration("load1000", 30, 150, 180);
        assertProfileDuration("load5000", 60, 300, 360);
        assertProfileDuration("load10000", 120, 480, 600);
        assertThrows(IllegalArgumentException.class,
                () -> new PerfSettings(Map.of("PERF_PROFILE", "load2000")));
        assertThrows(IllegalArgumentException.class,
                () -> new PerfSettings(Map.of("PERF_PROFILE", "load4000")));
    }

    private static void assertProfileDuration(String name, int ramp, int hold, int total) {
        PerfSettings profile = new PerfSettings(Map.of("PERF_PROFILE", name));
        assertEquals(ramp, profile.rampSeconds(), name + " ramp");
        assertEquals(hold, profile.holdSeconds(), name + " hold");
        assertEquals(total, profile.rampSeconds() + profile.holdSeconds(), name + " total duration");
    }

    @Test
    void invalidProfileAndInvalidNumbersFailBeforeTheRun() {
        assertThrows(IllegalArgumentException.class,
                () -> new PerfSettings(Map.of("PERF_PROFILE", "load")));
        assertThrows(IllegalArgumentException.class,
                () -> new PerfSettings(Map.of("PERF_USERS", "zero")).users());
        assertThrows(IllegalArgumentException.class,
                () -> new PerfSettings(Map.of("PERF_USERS", "0")).users());
        assertThrows(IllegalArgumentException.class,
                () -> new PerfSettings(Map.of("PERF_TRANSACTION_LIMIT", "101")).transactionLimit());
        assertThrows(IllegalArgumentException.class,
                () -> new PerfSettings(Map.of("PERF_MAX_FAILED_PERCENT", "101")).maxFailedPercent());
        assertThrows(IllegalArgumentException.class,
                () -> new PerfSettings(Map.of("PERF_BUDGET_CONCURRENT_UPDATES", "1"))
                        .budgetConcurrentUpdates());
    }

    @Test
    void forwardedForGivesEachOfTenThousandVirtualUsersADistinctIPv4Address() {
        Set<String> addresses = LongStream.rangeClosed(1, 10_000)
                .mapToObj(PerfSteps::forwardedFor)
                .collect(Collectors.toSet());
        assertEquals(10_000, addresses.size());
        assertTrue(addresses.stream().allMatch(address ->
                address.matches("198\\.18\\.\\d{1,3}\\.\\d{1,3}")));
    }

    @Test
    void monthsDefaultToConfiguredMonthAndPreviousMonth() {
        PerfSettings settings = new PerfSettings(Map.of("PERF_MONTH", "2026-01"));
        assertEquals("2026-01", settings.month());
        assertEquals(List.of("2026-01", "2025-12"), settings.months());

        PerfSettings explicit = new PerfSettings(Map.of(
                "PERF_MONTHS", "2026-03, 2026-02,2026-03"));
        assertEquals(List.of("2026-03", "2026-02"), explicit.months());
        assertThrows(IllegalArgumentException.class,
                () -> new PerfSettings(Map.of("PERF_MONTH", "2026-13")).month());
    }

    @Test
    void credentialsComeOnlyFromTheEnvironment() {
        PerfSettings missing = new PerfSettings(Map.of());
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class, missing::credentials);
        assertTrue(error.getMessage().contains("PERF_LOGIN"));

        PerfSettings single = new PerfSettings(Map.of(
                "PERF_LOGIN", " perf-user@example.test ",
                "PERF_PASSWORD", "not-a-real-password"
        ));
        assertEquals("perf-user@example.test", single.credentials().get(0).login());
        assertEquals("not-a-real-password", single.credentials().get(0).password());

        PerfSettings both = new PerfSettings(Map.of(
                "PERF_LOGIN", "a@example.test",
                "PERF_PASSWORD", "not-a-real-password",
                "PERF_USERS_FILE", "users.csv"
        ));
        assertThrows(IllegalArgumentException.class, both::credentials);
    }

    @Test
    void csvFeederFileSupportsQuotedPasswordsAndRejectsBadHeader() throws IOException {
        Path csv = tempDir.resolve("users.csv");
        Files.writeString(csv, "login,password\n"
                + "user1@example.test,\"pa,ss\"\"word\"\n"
                + "user2@example.test,second-password\n", StandardCharsets.UTF_8);

        PerfSettings settings = new PerfSettings(Map.of(
                "PERF_USERS_FILE", csv.toAbsolutePath().toString()));
        assertEquals(2, settings.credentials().size());
        assertEquals("user1@example.test", settings.credentials().get(0).login());
        assertEquals("pa,ss\"word", settings.credentials().get(0).password());
        assertEquals("second-password", settings.credentials().get(1).password());

        Path bad = tempDir.resolve("bad.csv");
        Files.writeString(bad, "email,secret\nuser@example.test,password\n", StandardCharsets.UTF_8);
        PerfSettings badSettings = new PerfSettings(Map.of("PERF_USERS_FILE", bad.toString()));
        assertThrows(IllegalArgumentException.class, badSettings::credentials);
    }

    @Test
    void targetGuardsProtectProductionAndHeavyProfiles() {
        Map<String, String> safe = baseEnv();
        safe.put("PERF_BASE_URL", "http://127.0.0.1:18080");
        new PerfSettings(safe).validateTarget(false, false);

        Map<String, String> production = new HashMap<>(safe);
        production.put("PERF_TARGET_ENV", "production");
        assertThrows(IllegalArgumentException.class,
                () -> new PerfSettings(production).validateTarget(false, false));

        Map<String, String> looksLikeProd = new HashMap<>(safe);
        looksLikeProd.put("PERF_BASE_URL", "https://budget-prod.example.com");
        looksLikeProd.put("PERF_ALLOW_REMOTE_TARGET", "true");
        assertThrows(IllegalArgumentException.class,
                () -> new PerfSettings(looksLikeProd).validateTarget(false, false));

        Map<String, String> remote = new HashMap<>(safe);
        remote.put("PERF_BASE_URL", "https://staging.example.com");
        remote.put("PERF_TARGET_ENV", "staging");
        assertThrows(IllegalArgumentException.class,
                () -> new PerfSettings(remote).validateTarget(false, false));
        remote.put("PERF_ALLOW_REMOTE_TARGET", "true");
        new PerfSettings(remote).validateTarget(false, false);

        Map<String, String> stress = new HashMap<>(safe);
        stress.put("PERF_PROFILE", "stress");
        assertThrows(IllegalArgumentException.class,
                () -> new PerfSettings(stress).validateTarget(false, false));
        stress.put("PERF_CONFIRM_NON_PROD", "true");
        new PerfSettings(stress).validateTarget(false, false);

        for (String profile : List.of("load1000", "load5000", "load10000")) {
            Map<String, String> highScale = new HashMap<>(safe);
            highScale.put("PERF_PROFILE", profile);
            assertThrows(IllegalArgumentException.class,
                    () -> new PerfSettings(highScale).validateTarget(false, false), profile);
            highScale.put("PERF_CONFIRM_NON_PROD", "true");
            new PerfSettings(highScale).validateTarget(false, false);
        }
    }

    @Test
    void writeScenariosRequireExplicitOptInAndDistinctAccounts() {
        Map<String, String> env = baseEnv();
        assertThrows(IllegalArgumentException.class,
                () -> new PerfSettings(env).validateTarget(true, true));
        env.put("PERF_ALLOW_WRITES", "true");
        new PerfSettings(env).validateTarget(true, true);

        env.put("PERF_USERS", "2");
        assertThrows(IllegalArgumentException.class,
                () -> new PerfSettings(env).validateTarget(true, true));

        env.remove("PERF_LOGIN");
        env.remove("PERF_PASSWORD");
        env.put("PERF_USERS_FILE", tempDir.resolve("users.csv").toAbsolutePath().toString());
        try {
            Files.writeString(tempDir.resolve("users.csv"),
                    "login,password\nuser1@example.test,not-a-real-password\n"
                            + "user1@example.test,not-a-real-password-2\n", StandardCharsets.UTF_8);
            assertThrows(IllegalArgumentException.class,
                    () -> new PerfSettings(env).validateTarget(true, true));
            Files.writeString(tempDir.resolve("users.csv"),
                    "login,password\nuser1@example.test,not-a-real-password\n"
                            + "user2@example.test,not-a-real-password\n", StandardCharsets.UTF_8);
            new PerfSettings(env).validateTarget(true, true);
        } catch (IOException exception) {
            throw new IllegalStateException(exception);
        }
    }

    private static Map<String, String> baseEnv() {
        Map<String, String> env = new HashMap<>();
        env.put("PERF_BASE_URL", "http://localhost:18080");
        env.put("PERF_TARGET_ENV", "local");
        env.put("PERF_LOGIN", "perf-user@example.test");
        env.put("PERF_PASSWORD", "not-a-real-password");
        env.put("PERF_USERS", "1");
        return env;
    }
}
