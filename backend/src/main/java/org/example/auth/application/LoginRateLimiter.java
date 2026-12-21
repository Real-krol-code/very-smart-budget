package org.example.auth.application;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class LoginRateLimiter {

    private final ConcurrentHashMap<String, Deque<Long>> attempts = new ConcurrentHashMap<>();
    private final int maxAttempts;
    private final long windowMillis;

    public LoginRateLimiter(
            @Value("${app.rate-limit.max-attempts:5}") int maxAttempts,
            @Value("${app.rate-limit.window-seconds:60}") long windowSeconds) {
        this.maxAttempts = maxAttempts;
        this.windowMillis = windowSeconds * 1000;
    }

    public boolean tryAcquire(String key) {
        long now = System.currentTimeMillis();
        Deque<Long> window = attempts.computeIfAbsent(key, k -> new ArrayDeque<>());
        synchronized (window) {
            evict(window, now);
            if (window.size() >= maxAttempts) {
                return false;
            }
            window.addLast(now);
            return true;
        }
    }

    public long retryAfterSeconds(String key) {
        Deque<Long> window = attempts.get(key);
        if (window == null) {
            return 0;
        }
        synchronized (window) {
            evict(window, System.currentTimeMillis());
            Long oldest = window.peekFirst();
            if (oldest == null) {
                return 0;
            }
            long retryAt = oldest + windowMillis;
            return Math.max(1, (retryAt - System.currentTimeMillis() + 999) / 1000);
        }
    }

    public void reset() {
        attempts.clear();
    }

    private void evict(Deque<Long> window, long now) {
        long cutoff = now - windowMillis;
        while (!window.isEmpty() && window.peekFirst() <= cutoff) {
            window.pollFirst();
        }
    }
}