package org.example.auth.bootstrap;

import org.example.auth.persistence.UserRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.Locale;

@Component
@Profile("local")
@ConditionalOnProperty(
        prefix = "app.bootstrap",
        name = "enabled",
        havingValue = "true"
)
public class BootstrapAccountsRunner implements ApplicationRunner {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final String email;
    private final String password;

    public BootstrapAccountsRunner(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            @Value("${app.bootstrap.user.email:}") String email,
            @Value("${app.bootstrap.user.password:}") String password
    ) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.email = email;
        this.password = password;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (email.isBlank() && password.isBlank()) {
            return;
        }

        if (email.isBlank() || password.isBlank()) {
            throw new IllegalStateException("Нужно задать email и пароль");
        }

        int passwordBytes = password.getBytes(StandardCharsets.UTF_8).length;

        if (password.codePointCount(0, password.length()) < 12 || passwordBytes > 72) {
            throw new IllegalStateException(
                    "Пароль должен содержать минимум 12 символов и занимать не более 72 байт"
            );
        }

        userRepository.insertIfAbsent(
                email.trim().toLowerCase(Locale.ROOT),
                passwordEncoder.encode(password)
        );
    }
}
