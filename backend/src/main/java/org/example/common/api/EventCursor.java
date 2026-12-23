package org.example.common.api;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

@Component
public class EventCursor {
    public interface Entry {
        UUID id();
        OffsetDateTime timestamp();
    }

    public record Position(OffsetDateTime time, UUID id) {}
    public record Page<T>(List<T> items, String nextCursor) {}

    private final SecretKeySpec key;
    private final long lifetime;

    public EventCursor(@Value("${app.jwt.secret-base64}") String secret,
                       @Value("${app.cursor-lifetime-seconds:900}") long lifetime) {
        this.key = new SecretKeySpec(Base64.getDecoder().decode(secret), "HmacSHA256");
        this.lifetime = lifetime;
    }

    public Position decode(String cursor, String scope, int limit) {
        if (limit < 1 || limit > 100) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", "limit должен быть от 1 до 100");
        }
        if (cursor == null) {
            return null;
        }
        try {
            String[] fields = cursor.split("[.]", -1);
            if (cursor.length() > 512 || fields.length != 2 || !MessageDigest.isEqual(
                    sign(scope, limit, fields[0]), Base64.getUrlDecoder().decode(fields[1]))) {
                throw new IllegalArgumentException();
            }
            String[] data = new String(Base64.getUrlDecoder().decode(fields[0]),
                    StandardCharsets.UTF_8).split("/", -1);
            if (data.length != 3) {
                throw new IllegalArgumentException();
            }
            if (Instant.now().getEpochSecond() >= Long.parseLong(data[2])) {
                throw new ApiException(HttpStatus.GONE, "CURSOR_EXPIRED", "Срок действия курсора истёк");
            }
            return new Position(OffsetDateTime.parse(data[0]), UUID.fromString(data[1]));
        } catch (IllegalArgumentException | java.time.DateTimeException ex) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", "Неверный курсор");
        }
    }

    public <T extends Entry> Page<T> page(List<T> rows, int limit, String scope) {
        if (rows.size() <= limit) {
            return new Page<>(rows, null);
        }
        T last = rows.get(limit - 1);
        String payload = last.timestamp() + "/" + last.id() + "/" + Instant.now().plusSeconds(lifetime).getEpochSecond();
        var encoder = Base64.getUrlEncoder().withoutPadding();
        String encoded = encoder.encodeToString(payload.getBytes(StandardCharsets.UTF_8));
        return new Page<>(List.copyOf(rows.subList(0, limit)),
                encoded + "." + encoder.encodeToString(sign(scope, limit, encoded)));
    }

    private byte[] sign(String scope, int limit, String payload) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(key);
            return mac.doFinal(("event-page/" + scope + "/" + limit + "/" + payload)
                    .getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException(ex);
        }
    }
}
