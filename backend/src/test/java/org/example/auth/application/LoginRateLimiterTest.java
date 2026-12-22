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
@Feature("Ограничение частоты запросов входа")
class LoginRateLimiterTest {

    @Test
    @Story("Скользящее окно")
    @DisplayName("Лимит достигается ровно на N-й попытке, Retry-After отсчитывается от старейшей")
    @Severity(SeverityLevel.CRITICAL)
    void enforcesLimitAndReportsRetryAfter() {
        AtomicLong now = new AtomicLong(1_000_000L);
        LoginRateLimiter limiter = new LoginRateLimiter(2, 10, now::get);

        assertTrue(limiter.tryAcquire("user"));
        now.addAndGet(1_000L);
        assertTrue(limiter.tryAcquire("user"));
        assertFalse(limiter.tryAcquire("user"));
        assertEquals(9L, limiter.retryAfterSeconds("user"));
        assertEquals(0L, limiter.retryAfterSeconds("another-user"));
    }

    @Test
    @Story("Скользящее окно")
    @DisplayName("Истёкшие попытки удаляются, после чего вход снова разрешён")
    @Severity(SeverityLevel.NORMAL)
    void evictsExpiredAttempts() {
        AtomicLong now = new AtomicLong(0L);
        LoginRateLimiter limiter = new LoginRateLimiter(2, 5, now::get);

        assertTrue(limiter.tryAcquire("user"));
        now.set(1_000L);
        assertTrue(limiter.tryAcquire("user"));
        now.set(3_500L);
        assertFalse(limiter.tryAcquire("user"));
        assertEquals(2L, limiter.retryAfterSeconds("user"));

        now.set(6_000L);
        assertEquals(0L, limiter.retryAfterSeconds("user"));
        assertTrue(limiter.tryAcquire("user"));
    }

    @Test
    @Story("Сброс лимитера")
    @DisplayName("Сброс очищает историю попыток")
    @Severity(SeverityLevel.NORMAL)
    void resetClearsAttempts() {
        AtomicLong now = new AtomicLong(0L);
        LoginRateLimiter limiter = new LoginRateLimiter(1, 60, now::get);

        assertTrue(limiter.tryAcquire("user"));
        assertFalse(limiter.tryAcquire("user"));
        limiter.reset();
        assertEquals(0L, limiter.retryAfterSeconds("user"));
        assertTrue(limiter.tryAcquire("user"));
    }
}
