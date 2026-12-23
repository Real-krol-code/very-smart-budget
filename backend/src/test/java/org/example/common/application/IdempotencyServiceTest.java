package org.example.common.application;

import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import io.qameta.allure.Story;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Epic("Общие компоненты")
@Feature("Идемпотентность")
class IdempotencyServiceTest {

    @Test
    @Story("Идемпотентность")
    @DisplayName("Сбой криптопровайдера SHA-256 преобразуется в IllegalStateException")
    @Severity(SeverityLevel.NORMAL)
    void wrapsHashFailure() {
        IdempotencyRepository repository = mock(IdempotencyRepository.class);
        IdempotencyService service = new IdempotencyService(
                repository,
                JsonMapper.builder().build()
        );
        when(repository.normalize(anyString())).thenReturn("normalized");

        try (var digest = mockStatic(MessageDigest.class)) {
            digest.when(() -> MessageDigest.getInstance("SHA-256"))
                    .thenThrow(new NoSuchAlgorithmException("unavailable"));

            assertThrows(
                    IllegalStateException.class,
                    () -> service.create(
                            UUID.randomUUID(),
                            "OP",
                            "resource",
                            "key",
                            new Request("value"),
                            String.class,
                            () -> "result"
                    )
            );
        }

        verify(repository).normalize(anyString());
    }

    private record Request(String value) {
    }
}
