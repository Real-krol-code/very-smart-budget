package org.example.auth.api;

public record LoginResponse(
        String accessToken,
        String tokenType,
        long expiresInSeconds
) {
    @Override
    public String toString() {
        return "LoginResponse[redacted]";
    }
}
