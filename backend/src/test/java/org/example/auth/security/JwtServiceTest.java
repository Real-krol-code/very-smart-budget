package org.example.auth.security;

import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.example.auth.domain.Actor;
import org.junit.jupiter.api.Test;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

class JwtServiceTest {

    private static final String ISSUER = "test-issuer";

    private static final String SECRET = Base64.getEncoder().encodeToString(
            "01234567890123456789012345678901"
                    .getBytes(StandardCharsets.UTF_8)
    );

    private static final SecretKey SIGNING_KEY = Keys.hmacShaKeyFor(
            Decoders.BASE64.decode(SECRET)
    );

    @Test
    void createsTokenWithInternalUserIdWithoutRole() {
        JwtService jwtService = new JwtService(SECRET, ISSUER, 900);
        UUID userId = UUID.randomUUID();

        String token = jwtService.generateAccessToken(userId);
        Actor actor = jwtService.parseAccessToken(token);

        var claims = Jwts.parser()
                .verifyWith(SIGNING_KEY)
                .requireIssuer(ISSUER)
                .build()
                .parseSignedClaims(token)
                .getPayload();

        assertEquals(userId.toString(), actor.userId());
        assertEquals(userId.toString(), claims.getSubject());
        assertFalse(claims.containsKey("role"));
        assertEquals(900L, jwtService.getExpirationSeconds());
        assertEquals(
                900L,
                (claims.getExpiration().getTime() - claims.getIssuedAt().getTime()) / 1000
        );
    }

    @Test
    void rejectsTokenWithModifiedSignature() {
        JwtService jwtService = new JwtService(SECRET, ISSUER, 900);
        String token = jwtService.generateAccessToken(UUID.randomUUID());

        String[] parts = token.split("\\.");
        char replacement = parts[2].charAt(0) == 'A' ? 'B' : 'A';

        String modifiedToken = parts[0]
                + "."
                + parts[1]
                + "."
                + replacement
                + parts[2].substring(1);

        assertThrows(
                JwtException.class,
                () -> jwtService.parseAccessToken(modifiedToken)
        );
    }

    @Test
    void rejectsExpiredToken() {
        JwtService jwtService = new JwtService(SECRET, ISSUER, 900);
        Instant now = Instant.now();

        String token = Jwts.builder()
                .issuer(ISSUER)
                .subject(UUID.randomUUID().toString())
                .issuedAt(Date.from(now.minusSeconds(120)))
                .expiration(Date.from(now.minusSeconds(60)))
                .signWith(SIGNING_KEY, Jwts.SIG.HS256)
                .compact();

        assertThrows(
                JwtException.class,
                () -> jwtService.parseAccessToken(token)
        );
    }

    @Test
    void rejectsTokenWithDifferentIssuer() {
        JwtService jwtService = new JwtService(SECRET, ISSUER, 900);

        String token = Jwts.builder()
                .issuer("another-issuer")
                .subject(UUID.randomUUID().toString())
                .expiration(Date.from(Instant.now().plusSeconds(900)))
                .signWith(SIGNING_KEY, Jwts.SIG.HS256)
                .compact();

        assertThrows(
                JwtException.class,
                () -> jwtService.parseAccessToken(token)
        );
    }

    @Test
    void rejectsTokenWithoutExpiration() {
        JwtService jwtService = new JwtService(SECRET, ISSUER, 900);

        String token = Jwts.builder()
                .issuer(ISSUER)
                .subject(UUID.randomUUID().toString())
                .signWith(SIGNING_KEY, Jwts.SIG.HS256)
                .compact();

        assertThrows(
                JwtException.class,
                () -> jwtService.parseAccessToken(token)
        );
    }

    @Test
    void rejectsTokenWithoutSubject() {
        JwtService jwtService = new JwtService(SECRET, ISSUER, 900);

        String token = Jwts.builder()
                .issuer(ISSUER)
                .expiration(Date.from(Instant.now().plusSeconds(900)))
                .signWith(SIGNING_KEY, Jwts.SIG.HS256)
                .compact();

        assertThrows(
                JwtException.class,
                () -> jwtService.parseAccessToken(token)
        );
    }

    @Test
    void rejectsNonPositiveExpiration() {
        assertThrows(
                IllegalArgumentException.class,
                () -> new JwtService(SECRET, ISSUER, 0)
        );
    }
}