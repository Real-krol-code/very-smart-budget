package org.example.auth.application;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

/**
 * In-memory sliding-window limiter with opportunistic cleanup of expired keys.
 *
 * <p>The key space is attacker-controlled for login attempts, therefore the
 * number of tracked keys is bounded as well. Once the cap is reached, new keys
 * are rejected (fail closed) until the window advances.</p>
 */
final class SlidingWindowRateLimiter {

    static final int CLEANUP_THRESHOLD = 1024;
    static final int MAX_TRACKED_KEYS = 10_000;

    private final ConcurrentHashMap<String, Deque<Long>> attempts =
            new ConcurrentHashMap<>();
    private final int maxAttempts;
    private final long windowMillis;
    private final LongSupplier nowMillis;
    private final int cleanupThreshold;
    private final int maxTrackedKeys;

    SlidingWindowRateLimiter(int maxAttempts, long windowSeconds, LongSupplier nowMillis) {
        this(maxAttempts, windowSeconds, nowMillis, CLEANUP_THRESHOLD, MAX_TRACKED_KEYS);
    }

    SlidingWindowRateLimiter(
            int maxAttempts,
            long windowSeconds,
            LongSupplier nowMillis,
            int cleanupThreshold,
            int maxTrackedKeys
    ) {
        this.maxAttempts = maxAttempts;
        this.windowMillis = windowSeconds * 1000;
        this.nowMillis = nowMillis;
        this.cleanupThreshold = cleanupThreshold;
        this.maxTrackedKeys = maxTrackedKeys;
    }

    boolean tryAcquire(String key) {
        long now = nowMillis.getAsLong();

        if (!attempts.containsKey(key)
                && attempts.size() >= maxTrackedKeys) {
            evictExpired(now);
            if (attempts.size() >= maxTrackedKeys) {
                return false;
            }
        }

        Deque<Long> window = attempts.computeIfAbsent(key, ignored -> new ArrayDeque<>());
        synchronized (window) {
            evict(window, now);
            if (window.size() >= maxAttempts) {
                return false;
            }
            window.addLast(now);
        }

        if (attempts.size() > cleanupThreshold) {
            evictExpired(now);
        }
        return true;
    }

    long retryAfterSeconds(String key) {
        Deque<Long> window = attempts.get(key);
        if (window == null) {
            return 0;
        }
        synchronized (window) {
            long now = nowMillis.getAsLong();
            evict(window, now);
            Long oldest = window.peekFirst();
            if (oldest == null) {
                attempts.remove(key, window);
                return 0;
            }
            long retryAt = oldest + windowMillis;
            return Math.max(1, (retryAt - now + 999) / 1000);
        }
    }

    void reset() {
        attempts.clear();
    }

    private void evictExpired(long now) {
        for (var entry : attempts.entrySet()) {
            Deque<Long> window = entry.getValue();
            synchronized (window) {
                evict(window, now);
                if (window.isEmpty()) {
                    attempts.remove(entry.getKey(), window);
                }
            }
        }
    }

    private void evict(Deque<Long> window, long now) {
        long cutoff = now - windowMillis;
        while (!window.isEmpty() && window.peekFirst() <= cutoff) {
            window.pollFirst();
        }
    }
}
