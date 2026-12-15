package org.example.auth.security;

import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import io.qameta.allure.Story;
import org.example.auth.domain.Actor;
import org.junit.jupiter.api.DisplayName;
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

@Epic("Аутентификация")
@Feature("JWT-токены")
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
    @Story("Формирование токена")
    @DisplayName("Токен содержит идентификатор пользователя, издателя и срок действия")
    @Severity(SeverityLevel.BLOCKER)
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

        assertEquals(userId, actor.userId());
        assertEquals(userId.toString(), claims.getSubject());
        assertFalse(claims.containsKey("role"));
        assertEquals(900L, jwtService.getExpirationSeconds());
        assertEquals(
                900L,
                (claims.getExpiration().getTime() - claims.getIssuedAt().getTime()) / 1000
        );
    }

    @Test
    @Story("Валидация токена")
    @DisplayName("Токен с изменённой подписью отклоняется")
    @Severity(SeverityLevel.CRITICAL)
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
    @Story("Валидация токена")
    @DisplayName("Просроченный токен отклоняется")
    @Severity(SeverityLevel.CRITICAL)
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
    @Story("Валидация токена")
    @DisplayName("Токен, выпущенный другим издателем, отклоняется")
    @Severity(SeverityLevel.CRITICAL)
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
    @Story("Валидация токена")
    @DisplayName("Токен без срока действия отклоняется")
    @Severity(SeverityLevel.CRITICAL)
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
    @Story("Валидация токена")
    @DisplayName("Токен без субъекта отклоняется")
    @Severity(SeverityLevel.CRITICAL)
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
    @Story("Конфигурация токена")
    @DisplayName("Неположительный срок жизни токена запрещён")
    @Severity(SeverityLevel.NORMAL)
    void rejectsNonPositiveExpiration() {
        assertThrows(
                IllegalArgumentException.class,
                () -> new JwtService(SECRET, ISSUER, 0)
        );
    }

    @Test
    @Story("Конфигурация токена")
    @DisplayName("Пустой или отсутствующий issuer запрещён")
    @Severity(SeverityLevel.NORMAL)
    void rejectsBlankIssuer() {
        assertThrows(
                IllegalArgumentException.class,
                () -> new JwtService(SECRET, " ", 900)
        );
        assertThrows(
                IllegalArgumentException.class,
                () -> new JwtService(SECRET, null, 900)
        );
    }

    @Test
    @Story("Валидация токена")
    @DisplayName("Токен с алгоритмом, отличным от HS256, отклоняется")
    @Severity(SeverityLevel.CRITICAL)
    void rejectsTokenWithUnexpectedAlgorithm() {
        String longSecret = Base64.getEncoder().encodeToString(
                ("01234567890123456789012345678901"
                        + "01234567890123456789012345678901")
                        .getBytes(StandardCharsets.UTF_8)
        );
        SecretKey key = Keys.hmacShaKeyFor(Decoders.BASE64.decode(longSecret));
        JwtService jwtService = new JwtService(longSecret, ISSUER, 900);
        String token = Jwts.builder()
                .issuer(ISSUER)
                .subject(UUID.randomUUID().toString())
                .issuedAt(Date.from(Instant.now()))
                .expiration(Date.from(Instant.now().plusSeconds(900)))
                .signWith(key, Jwts.SIG.HS512)
                .compact();

        assertThrows(
                JwtException.class,
                () -> jwtService.parseAccessToken(token)
        );
    }

    @Test
    @Story("Валидация токена")
    @DisplayName("Неканоническая запись UUID в subject отклоняется")
    @Severity(SeverityLevel.CRITICAL)
    void rejectsNonCanonicalUuidSubject() {
        JwtService jwtService = new JwtService(SECRET, ISSUER, 900);
        String token = Jwts.builder()
                .issuer(ISSUER)
                .subject("1-2-3-4-5")
                .issuedAt(Date.from(Instant.now()))
                .expiration(Date.from(Instant.now().plusSeconds(900)))
                .signWith(SIGNING_KEY, Jwts.SIG.HS256)
                .compact();

        assertThrows(
                JwtException.class,
                () -> jwtService.parseAccessToken(token)
        );
    }
}
