package org.example.auth.api;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.Locale;

public record RegisterRequest(
        @NotBlank(message = "Укажите почту")
        @Email(message = "Проверьте адрес почты")
        @Size(max = 320, message = "Адрес почты слишком длинный")
        String email,

        @NotBlank(message = "Укажите пароль")
        String password
) {
    public RegisterRequest {
        if (email != null) {
            email = email.strip().toLowerCase(Locale.ROOT);
        }
    }

    @Override
    public String toString() {
        return "RegisterRequest[redacted]";
    }
}
