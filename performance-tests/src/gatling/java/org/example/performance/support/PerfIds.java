package org.example.performance.support;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicLong;

/** Run-scoped identifiers used for write isolation and idempotency keys. */
public final class PerfIds {

    private static final AtomicLong SEQUENCE = new AtomicLong();
    private static final DateTimeFormatter STAMP =
            DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss").withZone(ZoneOffset.UTC);
    private static final String RUN_ID = computeRunId();

    private PerfIds() {
    }

    public static String runId() {
        return RUN_ID;
    }

    /** A new idempotency key or resource-name suffix, unique inside this JVM run. */
    public static String next(String prefix) {
        String base = sanitize(prefix) + "-" + RUN_ID + "-" + SEQUENCE.incrementAndGet();
        if (base.length() > 120) {
            base = base.substring(base.length() - 120);
        }
        return base;
    }

    private static String computeRunId() {
        String configured = System.getenv("PERF_RUN_ID");
        if (configured != null && !configured.isBlank()) {
            String sanitized = sanitize(configured);
            return sanitized.length() > 40 ? sanitized.substring(0, 40) : sanitized;
        }
        String random = Long.toHexString(ThreadLocalRandom.current().nextLong() & 0xFFFFFFL);
        return STAMP.format(Instant.now()) + "-" + random;
    }

    private static String sanitize(String value) {
        String sanitized = value.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9-]", "-");
        return sanitized.isEmpty() ? "perf" : sanitized;
    }
}
