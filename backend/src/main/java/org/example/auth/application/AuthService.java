package org.example.auth.application;

import io.jsonwebtoken.JwtException;
import org.example.auth.api.LoginRequest;
import org.example.auth.api.LoginResponse;
import org.example.auth.api.RegisterRequest;
import org.example.auth.domain.Actor;
import org.example.auth.domain.UserAccount;
import org.example.auth.persistence.UserRepository;
import org.example.auth.security.JwtService;
import org.example.budget.CategoryRepository;
import org.example.common.api.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.UUID;

@Service
public class AuthService implements AuthModule {

    private static final int MIN_PASSWORD_LENGTH = 12;
    private static final int MAX_PASSWORD_BYTES = 72;

    private final UserRepository userRepository;
    private final CategoryRepository categories;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final String dummyPasswordHash;

    public AuthService(
            UserRepository userRepository,
            CategoryRepository categories,
            PasswordEncoder passwordEncoder,
            JwtService jwtService
    ) {
        this.userRepository = userRepository;
        this.categories = categories;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.dummyPasswordHash = passwordEncoder.encode(
                UUID.randomUUID().toString()
        );
    }

    @Override
    @Transactional
    public LoginResponse register(RegisterRequest request) {
        if (request == null) {
            throw ApiException.invalid("request", "INVALID_REQUEST",
                    "Некорректный запрос");
        }

        if (request.email() == null || request.email().isBlank()) {
            throw ApiException.invalid("email", "INVALID_EMAIL",
                    "Укажите почту");
        }

        String password = request.password();
        if (password == null || password.isBlank()) {
            throw ApiException.invalid("password", "INVALID_PASSWORD",
                    "Укажите пароль");
        }

        if (password.codePointCount(0, password.length()) < MIN_PASSWORD_LENGTH
                || password.getBytes(StandardCharsets.UTF_8).length > MAX_PASSWORD_BYTES) {
            throw ApiException.invalid("password", "INVALID_PASSWORD_LENGTH",
                    "Пароль должен содержать минимум 12 символов и занимать не более 72 байт");
        }

        UUID userId = userRepository.insertIfAbsent(request.email(), passwordEncoder.encode(password))
                .orElseThrow(() -> new ApiException(HttpStatus.CONFLICT, "EMAIL_ALREADY_EXISTS",
                        "Эта почта уже зарегистрирована. Войдите в аккаунт."));
        categories.createStarterCategories(userId);
        return startSession(userId);
    }

    @Override
    public LoginResponse login(LoginRequest request) {
        if (request == null
                || request.login() == null
                || request.password() == null
                || request.login().isBlank()
                || request.password().isBlank()
                || request.password().getBytes(StandardCharsets.UTF_8).length > MAX_PASSWORD_BYTES) {
            throw new InvalidCredentialsException();
        }

        String login = request.login().trim().toLowerCase(Locale.ROOT);
        UserAccount account = userRepository.findByLogin(login).orElse(null);

        String passwordHash = account == null
                ? dummyPasswordHash
                : account.passwordHash();

        boolean passwordMatches = passwordEncoder.matches(
                request.password(),
                passwordHash
        );

        if (account == null
                || !passwordMatches
                || !"ACTIVE".equals(account.accountStatus())) {
            throw new InvalidCredentialsException();
        }

        return startSession(account.id());
    }

    private LoginResponse startSession(UUID userId) {
        userRepository.updateLastLoginAt(userId);
        return new LoginResponse(
                jwtService.generateAccessToken(userId),
                "Bearer",
                jwtService.getExpirationSeconds()
        );
    }

    @Override
    public Actor authenticate(String bearerToken) {
        Actor actor;

        try {
            actor = jwtService.parseAccessToken(bearerToken);
        } catch (JwtException | IllegalArgumentException exception) {
            throw new InvalidCredentialsException();
        }

        if (!userRepository.isActive(actor.userId())) {
            throw new InvalidCredentialsException();
        }

        return actor;
    }
}
