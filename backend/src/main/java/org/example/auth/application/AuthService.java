package org.example.auth.application;

import io.jsonwebtoken.JwtException;
import org.example.auth.api.LoginRequest;
import org.example.auth.api.LoginResponse;
import org.example.auth.domain.Actor;
import org.example.auth.domain.UserAccount;
import org.example.auth.persistence.UserRepository;
import org.example.auth.security.JwtService;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.UUID;

@Service
public class AuthService implements AuthModule {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final String dummyPasswordHash;

    public AuthService(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            JwtService jwtService
    ) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.dummyPasswordHash = passwordEncoder.encode(
                UUID.randomUUID().toString()
        );
    }

    @Override
    public LoginResponse login(LoginRequest request) {
        if (request == null
                || request.login() == null
                || request.password() == null
                || request.login().isBlank()
                || request.password().isBlank()
                || request.password().getBytes(StandardCharsets.UTF_8).length > 72) {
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

        userRepository.updateLastLoginAt(account.id());

        return new LoginResponse(
                jwtService.generateAccessToken(account.id()),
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

        if (!userRepository.isActive(UUID.fromString(actor.userId()))) {
            throw new InvalidCredentialsException();
        }

        return actor;
    }
}