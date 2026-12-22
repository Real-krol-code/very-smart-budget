package org.example.auth.api;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.example.auth.application.AuthModule;
import org.example.auth.application.LoginRateLimiter;
import org.example.auth.application.RateLimitExceededException;
import org.example.auth.domain.Actor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/v1/auth")
public class AuthController {

    private final AuthModule authModule;
    private final LoginRateLimiter rateLimiter;

    public AuthController(AuthModule authModule, LoginRateLimiter rateLimiter) {
        this.authModule = authModule;
        this.rateLimiter = rateLimiter;
    }

    @PostMapping("/register")
    public ResponseEntity<LoginResponse> register(@Valid @RequestBody RegisterRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .cacheControl(CacheControl.noStore())
                .body(authModule.register(request));
    }

    @PostMapping("/login")
    public ResponseEntity<LoginResponse> login(
            @Valid @RequestBody LoginRequest request,
            HttpServletRequest httpRequest
    ) {
        String clientKey = clientKey(httpRequest);
        if (!rateLimiter.tryAcquire(clientKey)) {
            throw new RateLimitExceededException(rateLimiter.retryAfterSeconds(clientKey));
        }
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(authModule.login(request));
    }

    @GetMapping("/me")
    public ResponseEntity<CurrentUserResponse> currentUser(
            @AuthenticationPrincipal Actor actor
    ) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(new CurrentUserResponse(actor.userId()));
    }

    private String clientKey(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }
}