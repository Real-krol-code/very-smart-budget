package org.example.auth.api;

import jakarta.validation.constraints.NotBlank;

public record LoginRequest(
        @NotBlank(message = "Обязательное поле")
        String login,

        @NotBlank(message = "Обязательное поле")
        String password
) {
}