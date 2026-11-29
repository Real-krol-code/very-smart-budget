package org.example.auth.domain;

import java.util.UUID;

public record UserAccount(
        UUID id,
        String email,
        String passwordHash,
        String accountStatus
) {
}