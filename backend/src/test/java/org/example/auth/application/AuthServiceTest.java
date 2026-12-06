package org.example.auth.application;

import io.jsonwebtoken.JwtException;
import org.example.auth.api.LoginRequest;
import org.example.auth.domain.Actor;
import org.example.auth.domain.UserAccount;
import org.example.auth.persistence.UserRepository;
import org.example.auth.security.JwtService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private JwtService jwtService;

    private BCryptPasswordEncoder passwordEncoder;
    private AuthService authService;
    private UUID userId;

    @BeforeEach
    void setUp() {
        passwordEncoder = new BCryptPasswordEncoder(4);
        authService = new AuthService(
                userRepository,
                passwordEncoder,
                jwtService
        );
        userId = UUID.randomUUID();
    }

    @Test
    void returnsAccessTokenForActiveUserWithCorrectPassword() {
        UserAccount account = account(
                "user@example.com",
                "correct-password",
                "ACTIVE"
        );

        when(userRepository.findByLogin("user@example.com"))
                .thenReturn(Optional.of(account));

        when(jwtService.generateAccessToken(userId))
                .thenReturn("signed.jwt.token");

        when(jwtService.getExpirationSeconds())
                .thenReturn(900L);

        var response = authService.login(new LoginRequest(
                " USER@example.com ",
                "correct-password"
        ));

        assertEquals("signed.jwt.token", response.accessToken());
        assertEquals("Bearer", response.tokenType());
        assertEquals(900L, response.expiresInSeconds());

        verify(userRepository).updateLastLoginAt(userId);
        verify(jwtService).generateAccessToken(userId);
    }

    @Test
    void rejectsWrongPassword() {
        UserAccount account = account(
                "user@example.com",
                "correct-password",
                "ACTIVE"
        );

        when(userRepository.findByLogin("user@example.com"))
                .thenReturn(Optional.of(account));

        assertThrows(
                InvalidCredentialsException.class,
                () -> authService.login(new LoginRequest(
                        "user@example.com",
                        "wrong-password"
                ))
        );

        verify(userRepository, never()).updateLastLoginAt(userId);
        verifyNoInteractions(jwtService);
    }

    @Test
    void rejectsBlockedAccountEvenWithCorrectPassword() {
        UserAccount account = account(
                "blocked@example.com",
                "correct-password",
                "BLOCKED"
        );

        when(userRepository.findByLogin("blocked@example.com"))
                .thenReturn(Optional.of(account));

        assertThrows(
                InvalidCredentialsException.class,
                () -> authService.login(new LoginRequest(
                        "blocked@example.com",
                        "correct-password"
                ))
        );

        verify(userRepository, never()).updateLastLoginAt(userId);
        verifyNoInteractions(jwtService);
    }

    @Test
    void rejectsDeletedAccount() {
        UserAccount account = account(
                "deleted@example.com",
                "correct-password",
                "DELETED"
        );

        when(userRepository.findByLogin("deleted@example.com"))
                .thenReturn(Optional.of(account));

        assertThrows(
                InvalidCredentialsException.class,
                () -> authService.login(new LoginRequest(
                        "deleted@example.com",
                        "correct-password"
                ))
        );

        verifyNoInteractions(jwtService);
    }

    @Test
    void rejectsUnknownLogin() {
        when(userRepository.findByLogin("unknown@example.com"))
                .thenReturn(Optional.empty());

        assertThrows(
                InvalidCredentialsException.class,
                () -> authService.login(new LoginRequest(
                        "unknown@example.com",
                        "some-password"
                ))
        );

        verifyNoInteractions(jwtService);
    }

    @Test
    void rejectsPasswordLongerThanBcryptLimitInBytes() {
        String password = "я".repeat(37);

        assertThrows(
                InvalidCredentialsException.class,
                () -> authService.login(new LoginRequest(
                        "user@example.com",
                        password
                ))
        );

        verifyNoInteractions(userRepository, jwtService);
    }

    @Test
    void authenticatesActiveAccount() {
        Actor actor = new Actor(userId.toString());

        when(jwtService.parseAccessToken("valid-token"))
                .thenReturn(actor);

        when(userRepository.isActive(userId))
                .thenReturn(true);

        assertEquals(actor, authService.authenticate("valid-token"));
    }

    @Test
    void rejectsTokenWhenAccountIsNoLongerActive() {
        when(jwtService.parseAccessToken("valid-token"))
                .thenReturn(new Actor(userId.toString()));

        when(userRepository.isActive(userId))
                .thenReturn(false);

        assertThrows(
                InvalidCredentialsException.class,
                () -> authService.authenticate("valid-token")
        );
    }

    @Test
    void rejectsInvalidToken() {
        when(jwtService.parseAccessToken("invalid-token"))
                .thenThrow(new JwtException("Invalid token"));

        assertThrows(
                InvalidCredentialsException.class,
                () -> authService.authenticate("invalid-token")
        );

        verifyNoInteractions(userRepository);
    }

    private UserAccount account(
            String email,
            String password,
            String status
    ) {
        return new UserAccount(
                userId,
                email,
                passwordEncoder.encode(password),
                status
        );
    }
}