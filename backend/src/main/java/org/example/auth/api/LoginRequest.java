package org.example.auth.api;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.validation.constraints.NotBlank;

@JsonIgnoreProperties(ignoreUnknown = true)
public record LoginRequest(
        @NotBlank(message = "Обязательное поле")
        String login,

        @NotBlank(message = "Обязательное поле")
        String password
) {
}
