package org.example.auth.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.example.auth.domain.Actor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;

@Component
public class JwtService {

    private final SecretKey signingKey;
    private final String issuer;
    private final long expirationSeconds;

    public JwtService(
            @Value("${app.jwt.secret-base64}") String secretBase64,
            @Value("${app.jwt.issuer:very-smart-budget}") String issuer,
            @Value("${app.jwt.expiration-seconds:900}") long expirationSeconds
    ) {
        if (expirationSeconds < 1) {
            throw new IllegalArgumentException("JWT expiration must be positive");
        }

        if (issuer == null || issuer.isBlank()) {
            throw new IllegalArgumentException("JWT issuer must not be blank");
        }

        this.signingKey = Keys.hmacShaKeyFor(
                Decoders.BASE64.decode(secretBase64)
        );
        this.issuer = issuer;
        this.expirationSeconds = expirationSeconds;
    }

    public String generateAccessToken(UUID userId) {
        Instant now = Instant.now();

        return Jwts.builder()
                .issuer(issuer)
                .subject(userId.toString())
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plusSeconds(expirationSeconds)))
                .signWith(signingKey, Jwts.SIG.HS256)
                .compact();
    }

    public Actor parseAccessToken(String token) {
        var jwt = Jwts.parser()
                .verifyWith(signingKey)
                .requireIssuer(issuer)
                .build()
                .parseSignedClaims(token);

        Claims claims = jwt.getPayload();

        if (!"HS256".equals(jwt.getHeader().getAlgorithm())
                || claims.getExpiration() == null
                || claims.getSubject() == null) {
            throw new JwtException("Invalid access token");
        }

        UUID userId = UUID.fromString(claims.getSubject());

        if (!userId.toString().equals(claims.getSubject())) {
            throw new JwtException("Invalid token subject");
        }

        return new Actor(userId.toString());
    }

    public long getExpirationSeconds() {
        return expirationSeconds;
    }
}