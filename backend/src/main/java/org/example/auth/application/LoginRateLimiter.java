package org.example.auth.application;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Locale;
import java.util.Objects;
import java.util.function.LongSupplier;

/**
 * Rate limits authentication endpoints.
 *
 * <p>Login attempts are limited both per client address and per account
 * (address + normalized login). Registration attempts are limited per client
 * address. All windows use a sliding time window.</p>
 */
@Component
public class LoginRateLimiter {

    private final SlidingWindowRateLimiter accountAttempts;
    private final SlidingWindowRateLimiter ipAttempts;
    private final SlidingWindowRateLimiter registrationAttempts;

    @Autowired
    public LoginRateLimiter(
            @Value("${app.rate-limit.max-attempts:5}") int maxAttempts,
            @Value("${app.rate-limit.ip-max-attempts:60}") int ipMaxAttempts,
            @Value("${app.rate-limit.registration-max-attempts:5}") int registrationMaxAttempts,
            @Value("${app.rate-limit.window-seconds:60}") long windowSeconds
    ) {
        this(maxAttempts, ipMaxAttempts, registrationMaxAttempts, windowSeconds,
                System::currentTimeMillis);
    }

    LoginRateLimiter(int maxAttempts, long windowSeconds, LongSupplier nowMillis) {
        this(maxAttempts, maxAttempts, maxAttempts, windowSeconds, nowMillis);
    }

    LoginRateLimiter(
            int maxAttempts,
            int ipMaxAttempts,
            int registrationMaxAttempts,
            long windowSeconds,
            LongSupplier nowMillis
    ) {
        this.accountAttempts =
                new SlidingWindowRateLimiter(maxAttempts, windowSeconds, nowMillis);
        this.ipAttempts =
                new SlidingWindowRateLimiter(ipMaxAttempts, windowSeconds, nowMillis);
        this.registrationAttempts =
                new SlidingWindowRateLimiter(registrationMaxAttempts, windowSeconds, nowMillis);
    }

    public boolean tryAcquireLogin(String clientIp, String login) {
        String ipKey = String.valueOf(clientIp);
        return ipAttempts.tryAcquire(ipKey)
                && accountAttempts.tryAcquire(loginKey(ipKey, login));
    }

    public long retryAfterSecondsForLogin(String clientIp, String login) {
        String ipKey = String.valueOf(clientIp);
        return Math.max(
                ipAttempts.retryAfterSeconds(ipKey),
                accountAttempts.retryAfterSeconds(loginKey(ipKey, login))
        );
    }

    public boolean tryAcquireRegistration(String clientIp) {
        return registrationAttempts.tryAcquire(String.valueOf(clientIp));
    }

    public long retryAfterSecondsForRegistration(String clientIp) {
        return registrationAttempts.retryAfterSeconds(String.valueOf(clientIp));
    }

    /**
     * Low-level single-window operation kept for callers/tests that need to
     * limit an arbitrary key.
     */
    public boolean tryAcquire(String key) {
        return accountAttempts.tryAcquire(key);
    }

    public long retryAfterSeconds(String key) {
        return accountAttempts.retryAfterSeconds(key);
    }

    public void reset() {
        accountAttempts.reset();
        ipAttempts.reset();
        registrationAttempts.reset();
    }

    private static String loginKey(String ipKey, String login) {
        String normalizedLogin = Objects.toString(login, "")
                .strip()
                .toLowerCase(Locale.ROOT);
        return ipKey + "|" + normalizedLogin;
    }
}
