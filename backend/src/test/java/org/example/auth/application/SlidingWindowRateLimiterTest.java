package org.example.auth.application;

import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import io.qameta.allure.Story;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Epic("Аутентификация")
@Feature("Скользящее окно rate limiting")
class SlidingWindowRateLimiterTest {

    @Test
    @Story("Ограниченность памяти")
    @DisplayName("Просроченные ключи вычищаются, а переполнение таблицы ключей закрывает новые")
    @Severity(SeverityLevel.CRITICAL)
    void cleansExpiredKeysAndFailsClosedAtKeyCap() {
        AtomicLong now = new AtomicLong(0L);
        SlidingWindowRateLimiter limiter =
                new SlidingWindowRateLimiter(1, 10, now::get, 2, 3);

        assertTrue(limiter.tryAcquire("a"));
        assertTrue(limiter.tryAcquire("b"));
        assertTrue(limiter.tryAcquire("c"));
        // "a" is an existing key: it must not be rejected by the key cap.
        assertFalse(limiter.tryAcquire("a"));
        // Table is full of live keys and cannot grow further.
        assertFalse(limiter.tryAcquire("d"));

        now.addAndGet(10_000L);
        assertTrue(limiter.tryAcquire("d"));
    }

    @Test
    @Story("Ограниченность памяти")
    @DisplayName("Активный ключ сохраняется при чистке, а истёкшие удаляются")
    @Severity(SeverityLevel.NORMAL)
    void keepsActiveKeysDuringCleanup() {
        AtomicLong now = new AtomicLong(0L);
        SlidingWindowRateLimiter limiter =
                new SlidingWindowRateLimiter(5, 10, now::get, 1, 100);

        assertTrue(limiter.tryAcquire("old"));
        now.addAndGet(5_000L);
        assertTrue(limiter.tryAcquire("fresh"));
        now.addAndGet(6_000L);
        assertTrue(limiter.tryAcquire("new")); // triggers cleanup, "old" expires

        assertEquals(0L, limiter.retryAfterSeconds("old"));
        assertTrue(limiter.retryAfterSeconds("fresh") > 0);
        assertTrue(limiter.retryAfterSeconds("new") > 0);
    }

    @Test
    @Story("Скользящее окно")
    @DisplayName("retryAfterSeconds возвращает 0 для отсутствующего и полностью истёкшего ключа")
    @Severity(SeverityLevel.NORMAL)
    void retryAfterHandlesMissingAndExpiredKeys() {
        AtomicLong now = new AtomicLong(0L);
        SlidingWindowRateLimiter limiter =
                new SlidingWindowRateLimiter(1, 5, now::get, 100, 100);

        assertEquals(0L, limiter.retryAfterSeconds("missing"));
        assertTrue(limiter.tryAcquire("key"));
        now.addAndGet(5_000L);
        assertEquals(0L, limiter.retryAfterSeconds("key"));
    }
}
