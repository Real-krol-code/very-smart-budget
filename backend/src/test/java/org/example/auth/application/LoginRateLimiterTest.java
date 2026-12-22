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

    @Test
    @Story("Лимит входа")
    @DisplayName("Лимит входа считается по паре IP + нормализованный логин и по общему IP")
    @Severity(SeverityLevel.CRITICAL)
    void loginIsLimitedPerIpAndPerNormalizedLogin() {
        AtomicLong now = new AtomicLong(0L);
        LoginRateLimiter limiter = new LoginRateLimiter(2, 4, 1, 60, now::get);

        assertTrue(limiter.tryAcquireLogin("198.51.100.1", "User@Example.COM"));
        assertTrue(limiter.tryAcquireLogin("198.51.100.1", " user@example.com "));
        assertFalse(limiter.tryAcquireLogin("198.51.100.1", "user@example.com"));
        assertTrue(limiter.tryAcquireLogin("198.51.100.1", "other@example.com"));
        assertFalse(limiter.tryAcquireLogin("198.51.100.1", "third@example.com"));
        assertTrue(limiter.tryAcquireLogin("198.51.100.2", "user@example.com"));

        assertTrue(limiter.retryAfterSecondsForLogin(
                "198.51.100.1", "user@example.com") > 0);
        assertEquals(0L, limiter.retryAfterSecondsForLogin(
                "198.51.100.9", "nobody@example.com"));
    }

    @Test
    @Story("Лимит входа")
    @DisplayName("Исчерпание общего IP-лимита блокирует новый логин до конца окна")
    @Severity(SeverityLevel.CRITICAL)
    void ipLimitBlocksNewLoginsUntilWindowExpires() {
        AtomicLong now = new AtomicLong(0L);
        LoginRateLimiter limiter = new LoginRateLimiter(10, 1, 5, 5, now::get);

        assertTrue(limiter.tryAcquireLogin("198.51.100.1", "first@example.com"));
        assertFalse(limiter.tryAcquireLogin("198.51.100.1", "second@example.com"));
        assertTrue(limiter.retryAfterSecondsForLogin(
                "198.51.100.1", "second@example.com") > 0);

        now.addAndGet(5_000L);
        assertTrue(limiter.tryAcquireLogin("198.51.100.1", "second@example.com"));
    }

    @Test
    @Story("Лимит регистрации")
    @DisplayName("Регистрация ограничена по IP и сообщает Retry-After")
    @Severity(SeverityLevel.CRITICAL)
    void registrationIsLimitedPerIp() {
        AtomicLong now = new AtomicLong(0L);
        LoginRateLimiter limiter = new LoginRateLimiter(10, 10, 1, 10, now::get);

        assertTrue(limiter.tryAcquireRegistration("198.51.100.1"));
        assertFalse(limiter.tryAcquireRegistration("198.51.100.1"));
        assertEquals(10L, limiter.retryAfterSecondsForRegistration("198.51.100.1"));
        assertTrue(limiter.tryAcquireRegistration("198.51.100.2"));

        now.addAndGet(10_000L);
        assertTrue(limiter.tryAcquireRegistration("198.51.100.1"));
    }

    @Test
    @Story("Сброс лимитера")
    @DisplayName("Сброс очищает лимиты входа и регистрации")
    @Severity(SeverityLevel.NORMAL)
    void resetClearsAllWindows() {
        AtomicLong now = new AtomicLong(0L);
        LoginRateLimiter limiter = new LoginRateLimiter(1, 1, 1, 60, now::get);
        limiter.tryAcquireLogin("198.51.100.1", "user@example.com");
        limiter.tryAcquireRegistration("198.51.100.1");

        limiter.reset();

        assertTrue(limiter.tryAcquireLogin("198.51.100.1", "user@example.com"));
        assertTrue(limiter.tryAcquireRegistration("198.51.100.1"));
    }
}
