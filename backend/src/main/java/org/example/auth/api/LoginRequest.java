package org.example.auth.api;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@JsonIgnoreProperties(ignoreUnknown = true)
public record LoginRequest(
        @NotBlank(message = "Обязательное поле")
        @Size(max = 320, message = "Логин слишком длинный")
        String login,

        @NotBlank(message = "Обязательное поле")
        @Size(max = 72, message = "Пароль слишком длинный")
        String password
) {
    @Override
    public String toString() {
        return "LoginRequest[redacted]";
    }
}
