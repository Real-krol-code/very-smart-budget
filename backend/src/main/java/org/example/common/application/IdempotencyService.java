package org.example.common.application;

import org.example.common.api.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.UUID;
import java.util.function.Supplier;

@Service
public class IdempotencyService {
    private final IdempotencyRepository repository;
    private final JsonMapper json;

    public IdempotencyService(IdempotencyRepository repository, JsonMapper json) {
        this.repository = repository;
        this.json = json;
    }

    @Transactional
    public <T> T create(UUID userId, String operation, String resource, String key,
                        Object request, Class<T> type, Supplier<T> command) {
        String requestHash = hash(repository.normalize(json.writeValueAsString(request)));
        var saved = repository.lockAndFind(userId, operation, resource, key);
        if (saved.isPresent()) {
            var previous = saved.get();
            if (!previous.requestHash().equals(requestHash)) {
                throw new ApiException(HttpStatus.CONFLICT, "IDEMPOTENCY_CONFLICT",
                        "Этот ключ уже использован с другим запросом");
            }
            return json.readValue(previous.result().body(), type);
        }

        T response = command.get();
        var result = new CommandResult(HttpStatus.CREATED.value(), json.writeValueAsString(response));
        repository.save(userId, operation, resource, key, requestHash, result);
        return response;
    }

    private String hash(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8));

            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }
}
