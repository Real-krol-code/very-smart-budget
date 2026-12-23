package org.example.performance.support;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Reads the runtime configuration of every simulation from environment
 * variables and {@code /performance-profiles.properties}.
 *
 * <p>No credential has a default. Nothing in this class writes secrets to the
 * console or to the report.</p>
 */
public final class PerfSettings {

    public enum Profile {
        SMOKE, NORMAL, STRESS, SOAK, LOAD1000, LOAD5000, LOAD10000;

        static Profile parse(String raw) {
            String value = raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
            return switch (value) {
                case "smoke" -> SMOKE;
                case "normal", "load25", "25" -> NORMAL;
                case "stress", "load100", "100" -> STRESS;
                case "load1000", "1000" -> LOAD1000;
                case "load5000", "5000" -> LOAD5000;
                case "load10000", "10000" -> LOAD10000;
                case "soak" -> SOAK;
                default -> throw new IllegalArgumentException(
                        "PERF_PROFILE must be one of smoke, load25 (alias normal or 25), "
                                + "load100 (alias stress or 100), load1000, load5000, "
                                + "load10000, soak; got: " + raw
                );
            };
        }

        public boolean heavy() {
            return this == STRESS || this == SOAK
                    || this == LOAD1000 || this == LOAD5000 || this == LOAD10000;
        }

        String key() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    public record Credential(String login, String password) {
        @Override
        public String toString() {
            // Never leak a password into a log line or an exception message.
            return "Credential[login=" + login + ", password=***]";
        }
    }

    private static final String DEFAULTS_RESOURCE = "/performance-profiles.properties";
    private static final Pattern MONTH = Pattern.compile("[0-9]{4}-(0[1-9]|1[0-2])");
    private static final Set<String> ALLOWED_TARGET_ENVS = Set.of("local", "test", "staging");
    private static final PerfSettings ENVIRONMENT = new PerfSettings(System.getenv());

    private final Map<String, String> env;
    private final Properties defaults;
    private final Profile profile;
    private List<Credential> credentialsCache;

    public PerfSettings(Map<String, String> environment) {
        this.env = Map.copyOf(environment);
        this.defaults = loadDefaults();
        this.profile = Profile.parse(text("PERF_PROFILE", "smoke"));
    }

    /** The process-wide settings used by simulations and their helpers. */
    public static PerfSettings current() {
        return ENVIRONMENT;
    }

    public Profile profile() {
        return profile;
    }

    public String baseUrl() {
        String value = text("PERF_BASE_URL", "http://localhost:8080");
        while (value.endsWith("/")) {
            value = value.substring(0, value.length() - 1);
        }
        return value;
    }

    public String targetEnv() {
        return text("PERF_TARGET_ENV", "local").toLowerCase(Locale.ROOT);
    }

    public int users() {
        return profileInt("PERF_USERS", "users", 1, 100_000);
    }

    public int rampSeconds() {
        return profileInt("PERF_RAMP_SECONDS", "ramp-seconds", 0, 86_400);
    }

    public int holdSeconds() {
        return profileInt("PERF_HOLD_SECONDS", "hold-seconds", 1, 604_800);
    }

    public int thinkTimeMs() {
        return profileInt("PERF_THINK_TIME_MS", "think-time-ms", 0, 600_000);
    }

    public double maxFailedPercent() {
        String raw = optional("PERF_MAX_FAILED_PERCENT");
        double value = raw == null
                ? Double.parseDouble(property("profile." + profile.key() + ".max-failed-percent"))
                : parseDouble("PERF_MAX_FAILED_PERCENT", raw);
        if (!(value >= 0.0 && value <= 100.0)) {
            throw new IllegalArgumentException("PERF_MAX_FAILED_PERCENT must be between 0 and 100");
        }
        return value;
    }

    public int transactionLimit() {
        return intFromEnvOr("PERF_TRANSACTION_LIMIT", "50", 1, 100);
    }

    public int pageLimit() {
        return intFromEnvOr("PERF_PAGE_LIMIT", "50", 1, 100);
    }

    public int budgetConcurrentUpdates() {
        return intFromEnvOr("PERF_BUDGET_CONCURRENT_UPDATES",
                property("budget.concurrent-updates"), 2, 8);
    }

    /** Month used for read filters. Defaults to the backend's current UTC month. */
    public String month() {
        String configured = optional("PERF_MONTH");
        String month = configured == null ? currentMonth() : validateMonth("PERF_MONTH", configured);
        return month;
    }

    /** Current month of the backend under test (app.time-zone defaults to UTC). */
    public String currentMonth() {
        String configured = optional("PERF_CURRENT_MONTH");
        return configured == null
                ? YearMonth.now(ZoneOffset.UTC).toString()
                : validateMonth("PERF_CURRENT_MONTH", configured);
    }

    /**
     * Months used by DashboardSimulation and FullUserJourneySimulation.
     * By default the configured month and the month before it are requested.
     */
    public List<String> months() {
        String configured = optional("PERF_MONTHS");
        if (configured == null) {
            String current = month();
            String previous = YearMonth.parse(current).minusMonths(1).toString();
            return List.of(current, previous);
        }
        List<String> result = new ArrayList<>();
        for (String part : configured.split(",")) {
            String value = part.trim();
            if (!value.isEmpty()) {
                result.add(validateMonth("PERF_MONTHS", value));
            }
        }
        if (result.isEmpty()) {
            throw new IllegalArgumentException("PERF_MONTHS must contain at least one YYYY-MM value");
        }
        return List.copyOf(new LinkedHashSet<>(result));
    }

    public String futureDate() {
        return LocalDate.now(ZoneOffset.UTC).plusDays(365).toString();
    }

    public String usersFile() {
        return optional("PERF_USERS_FILE");
    }

    public String transactionId() {
        return optional("PERF_TRANSACTION_ID");
    }

    public String budgetId() {
        return optional("PERF_BUDGET_ID");
    }

    public String goalId() {
        return optional("PERF_GOAL_ID");
    }

    public String notificationId() {
        return optional("PERF_NOTIFICATION_ID");
    }

    public String categoryId() {
        return optional("PERF_CATEGORY_ID");
    }

    /**
     * A single account comes from PERF_LOGIN/PERF_PASSWORD. A larger pool comes
     * from a two-column CSV (header: login,password) referenced by
     * PERF_USERS_FILE. Credentials are never stored in the repository.
     */
    public synchronized List<Credential> credentials() {
        if (credentialsCache != null) {
            return credentialsCache;
        }
        String file = usersFile();
        String login = raw("PERF_LOGIN");
        String password = raw("PERF_PASSWORD");
        boolean hasLogin = login != null && !login.isBlank();
        boolean hasPassword = password != null && !password.isBlank();
        if (file != null && (hasLogin || hasPassword)) {
            throw new IllegalArgumentException(
                    "Configure either PERF_USERS_FILE or PERF_LOGIN/PERF_PASSWORD, not both. "
                            + "For a single-account read-only run unset PERF_USERS_FILE; "
                            + "for a CSV account pool unset PERF_LOGIN and PERF_PASSWORD"
            );
        }
        List<Credential> loaded;
        if (file != null) {
            loaded = readUsersFile(file);
        } else if (hasLogin && hasPassword) {
            loaded = List.of(new Credential(login.trim(), password));
        } else {
            throw new IllegalArgumentException(
                    "No performance-test credentials: set PERF_LOGIN and PERF_PASSWORD, "
                            + "or PERF_USERS_FILE pointing to a CSV with header login,password"
            );
        }
        if (loaded.isEmpty()) {
            throw new IllegalArgumentException("The performance-test credential source is empty");
        }
        credentialsCache = List.copyOf(loaded);
        return credentialsCache;
    }

    /**
     * Validates the target before a single request is sent.
     *
     * @param writes           true for simulations that create or modify data
     * @param distinctAccounts true when each virtual user must own its data
     */
    public void validateTarget(boolean writes, boolean distinctAccounts) {
        String url = baseUrl();
        URI uri;
        try {
            uri = URI.create(url);
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException("PERF_BASE_URL is not a valid URI: " + url, exception);
        }
        if (uri.getScheme() == null
                || !(uri.getScheme().equalsIgnoreCase("http") || uri.getScheme().equalsIgnoreCase("https"))
                || uri.getHost() == null || uri.getHost().isBlank()) {
            throw new IllegalArgumentException("PERF_BASE_URL must be an absolute http(s) URL: " + url);
        }
        if (uri.getUserInfo() != null || uri.getRawQuery() != null || uri.getRawFragment() != null) {
            throw new IllegalArgumentException(
                    "PERF_BASE_URL must not contain credentials, a query string or a fragment"
            );
        }

        String targetEnv = targetEnv();
        if (!ALLOWED_TARGET_ENVS.contains(targetEnv)) {
            throw new IllegalArgumentException(
                    "PERF_TARGET_ENV must be one of " + ALLOWED_TARGET_ENVS
                            + "; production targets are forbidden"
            );
        }
        String host = uri.getHost().toLowerCase(Locale.ROOT);
        if (host.contains("prod")) {
            throw new IllegalArgumentException("Refusing a target whose host looks like production: " + host);
        }
        if (!isLocalHost(host) && !flag("PERF_ALLOW_REMOTE_TARGET")) {
            throw new IllegalArgumentException(
                    "Target host " + host + " is not local/private/test. "
                            + "For a dedicated remote test environment set PERF_ALLOW_REMOTE_TARGET=true"
            );
        }
        if (profile.heavy() && !flag("PERF_CONFIRM_NON_PROD")) {
            throw new IllegalArgumentException(
                    "Heavy profiles (load100/stress/load1000/load5000/load10000/soak) require confirmation. "
                            + "Confirm a dedicated non-production target with PERF_CONFIRM_NON_PROD=true"
            );
        }
        if (writes && !flag("PERF_ALLOW_WRITES")) {
            throw new IllegalArgumentException(
                    "This simulation creates or modifies data. "
                            + "Set PERF_ALLOW_WRITES=true only for a dedicated test database"
            );
        }
        // Fail before the first request when credentials are missing.
        List<Credential> available = credentials();
        if (writes && distinctAccounts && users() > 1) {
            if (available.size() < users()) {
                throw new IllegalArgumentException(
                        "Write isolation requires at least PERF_USERS=" + users()
                                + " credentials in PERF_USERS_FILE; found " + available.size()
                );
            }
            Set<String> firstLogins = new LinkedHashSet<>();
            for (int i = 0; i < users(); i++) {
                firstLogins.add(available.get(i).login().toLowerCase(Locale.ROOT));
            }
            if (firstLogins.size() < users()) {
                throw new IllegalArgumentException(
                        "The first " + users() + " rows of PERF_USERS_FILE must have distinct logins"
                );
            }
        }
        if (writes && distinctAccounts && users() == 1 && !available.isEmpty()) {
            // One writer, one account: always isolated by construction.
            return;
        }
    }

    /** Safe startup summary (never includes credentials). */
    public String summary() {
        return "profile=" + profile + " users=" + users()
                + " rampSeconds=" + rampSeconds() + " holdSeconds=" + holdSeconds()
                + " thinkTimeMs=" + thinkTimeMs() + " baseUrl=" + baseUrl()
                + " targetEnv=" + targetEnv();
    }

    private static boolean isLocalHost(String host) {
        String normalized = host.startsWith("[") && host.endsWith("]")
                ? host.substring(1, host.length() - 1)
                : host;
        if (normalized.equals("localhost") || normalized.equals("::1")
                || normalized.equals("host.docker.internal")) {
            return true;
        }
        if (normalized.startsWith("127.")) {
            return true;
        }
        if (normalized.startsWith("10.") || normalized.startsWith("192.168.")
                || normalized.matches("172\\.(1[6-9]|2[0-9]|3[01])\\..*")) {
            return true;
        }
        return normalized.endsWith(".local") || normalized.endsWith(".test")
                || normalized.endsWith(".internal");
    }

    private String validateMonth(String name, String value) {
        if (!MONTH.matcher(value).matches() || value.startsWith("0000")) {
            throw new IllegalArgumentException(name + " must be YYYY-MM; got: " + value);
        }
        try {
            YearMonth.parse(value);
        } catch (RuntimeException exception) {
            throw new IllegalArgumentException(name + " must be YYYY-MM; got: " + value, exception);
        }
        return value;
    }

    private List<Credential> readUsersFile(String file) {
        Path path = Path.of(file);
        if (!path.isAbsolute()) {
            path = Path.of("").toAbsolutePath().resolve(path).normalize();
        }
        if (!Files.isRegularFile(path)) {
            throw new IllegalArgumentException("PERF_USERS_FILE does not exist: " + path);
        }
        List<String> lines;
        try {
            lines = Files.readAllLines(path, StandardCharsets.UTF_8);
        } catch (IOException exception) {
            throw new IllegalArgumentException("Cannot read PERF_USERS_FILE: " + path, exception);
        }
        List<Credential> result = new ArrayList<>();
        boolean headerSeen = false;
        int lineNumber = 0;
        for (String original : lines) {
            lineNumber++;
            String line = original;
            if (lineNumber == 1 && line.startsWith("\uFEFF")) {
                line = line.substring(1);
            }
            if (line.isBlank()) {
                continue;
            }
            List<String> fields = parseCsvLine(line);
            if (!headerSeen) {
                headerSeen = true;
                if (fields.size() != 2
                        || !fields.get(0).trim().equalsIgnoreCase("login")
                        || !fields.get(1).trim().equalsIgnoreCase("password")) {
                    throw new IllegalArgumentException(
                            "PERF_USERS_FILE must start with the header login,password (line "
                                    + lineNumber + ")"
                    );
                }
                continue;
            }
            if (fields.size() != 2 || fields.get(0).isBlank() || fields.get(1).isBlank()) {
                throw new IllegalArgumentException(
                        "PERF_USERS_FILE line " + lineNumber + " must contain non-empty login,password"
                );
            }
            result.add(new Credential(fields.get(0).trim(), fields.get(1)));
        }
        if (!headerSeen) {
            throw new IllegalArgumentException("PERF_USERS_FILE has no header: " + path);
        }
        return result;
    }

    /**
     * Minimal RFC 4180-style parser for two-column CSV. Supports quoted fields
     * and doubled quotes so passwords containing commas are possible.
     */
    static List<String> parseCsvLine(String line) {
        List<String> fields = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (quoted) {
                if (c == '"') {
                    if (i + 1 < line.length() && line.charAt(i + 1) == '"') {
                        current.append('"');
                        i++;
                    } else {
                        quoted = false;
                    }
                } else {
                    current.append(c);
                }
            } else if (c == '"') {
                quoted = true;
            } else if (c == ',') {
                fields.add(current.toString());
                current.setLength(0);
            } else {
                current.append(c);
            }
        }
        if (quoted) {
            throw new IllegalArgumentException("Unterminated quoted field in PERF_USERS_FILE");
        }
        fields.add(current.toString());
        return Collections.unmodifiableList(fields);
    }

    private int profileInt(String envName, String propertySuffix, int min, int max) {
        String raw = optional(envName);
        int value;
        if (raw != null) {
            value = parseInt(envName, raw);
        } else {
            String property = property("profile." + profile.key() + "." + propertySuffix);
            value = parseInt("profile." + profile.key() + "." + propertySuffix, property);
        }
        if (value < min || value > max) {
            throw new IllegalArgumentException(envName + " must be between " + min + " and " + max);
        }
        return value;
    }

    private int intFromEnvOr(String envName, String fallback, int min, int max) {
        String raw = optional(envName);
        int value = raw == null ? parseInt(envName, fallback) : parseInt(envName, raw);
        if (value < min || value > max) {
            throw new IllegalArgumentException(envName + " must be between " + min + " and " + max);
        }
        return value;
    }

    private static int parseInt(String name, String raw) {
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException(name + " must be an integer; got: " + raw, exception);
        }
    }

    private static double parseDouble(String name, String raw) {
        try {
            return Double.parseDouble(raw.trim());
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException(name + " must be a number; got: " + raw, exception);
        }
    }

    private boolean flag(String name) {
        String raw = optional(name);
        return raw != null && raw.equalsIgnoreCase("true");
    }

    private String text(String name, String fallback) {
        String value = optional(name);
        return value == null ? fallback : value;
    }

    private String optional(String name) {
        String value = raw(name);
        return value == null || value.isBlank() ? null : value.trim();
    }

    private String raw(String name) {
        return env.get(name);
    }

    private String property(String key) {
        String value = defaults.getProperty(key);
        if (value == null) {
            throw new IllegalStateException("Missing performance preset property: " + key);
        }
        return value.trim();
    }

    private static Properties loadDefaults() {
        Properties loaded = new Properties();
        try (InputStream stream = PerfSettings.class.getResourceAsStream(DEFAULTS_RESOURCE)) {
            if (stream == null) {
                throw new IllegalStateException("Missing classpath resource " + DEFAULTS_RESOURCE);
            }
            loaded.load(stream);
        } catch (IOException exception) {
            throw new IllegalStateException("Cannot read " + DEFAULTS_RESOURCE, exception);
        }
        return loaded;
    }
}
