package org.example.auth.api;

import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.example.auth.application.AuthModule;
import org.example.auth.application.LoginRateLimiter;
import org.example.auth.application.RateLimitExceededException;
import org.example.auth.domain.Actor;
import org.example.auth.security.ClientIpResolver;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.ResponseStatus;

@RestController
@RequestMapping("/v1/auth")
public class AuthController {

    private final AuthModule authModule;
    private final LoginRateLimiter rateLimiter;
    private final ClientIpResolver clientIpResolver;

    public AuthController(
            AuthModule authModule,
            LoginRateLimiter rateLimiter,
            ClientIpResolver clientIpResolver
    ) {
        this.authModule = authModule;
        this.rateLimiter = rateLimiter;
        this.clientIpResolver = clientIpResolver;
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    @SecurityRequirements
    public ResponseEntity<LoginResponse> register(
            @Valid @RequestBody RegisterRequest request,
            HttpServletRequest httpRequest
    ) {
        String clientIp = clientIpResolver.resolve(httpRequest);
        if (!rateLimiter.tryAcquireRegistration(clientIp)) {
            throw new RateLimitExceededException(
                    rateLimiter.retryAfterSecondsForRegistration(clientIp)
            );
        }
        return ResponseEntity.status(HttpStatus.CREATED)
                .cacheControl(CacheControl.noStore())
                .body(authModule.register(request));
    }

    @PostMapping("/login")
    @SecurityRequirements
    public ResponseEntity<LoginResponse> login(
            @Valid @RequestBody LoginRequest request,
            HttpServletRequest httpRequest
    ) {
        String clientIp = clientIpResolver.resolve(httpRequest);
        if (!rateLimiter.tryAcquireLogin(clientIp, request.login())) {
            throw new RateLimitExceededException(
                    rateLimiter.retryAfterSecondsForLogin(clientIp, request.login())
            );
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
}
