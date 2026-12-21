package org.example.samebank;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Map;

@ConfigurationProperties(prefix = "same-bank")
public record SameBankProps(Map<String, Client> clients) {
    public record Client(String token) {}

    public String clientForToken(String token) {
        if (token == null || clients == null) return null;
        for (var e : clients.entrySet()) {
            if (e.getValue() != null && e.getValue().token() != null
                    && MessageDigest.isEqual(
                    token.getBytes(StandardCharsets.UTF_8),
                    e.getValue().token().getBytes(StandardCharsets.UTF_8))) {
                return e.getKey();
            }
        }
        return null;
    }
}
