package org.example.common.api;

import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import io.qameta.allure.Story;
import org.example.common.api.EventCursor.Entry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mockStatic;

@Epic("Общие компоненты")
@Feature("Курсоры событий")
class EventCursorTest {

    private static final String SECRET = "MDEyMzQ1Njc4OTAxMjM0NTY3ODkwMTIzNDU2Nzg5MDE=";
    private static final byte[] SECRET_BYTES = Base64.getDecoder().decode(SECRET);

    private EventCursor cursor;

    @BeforeEach
    void setUp() {
        cursor = new EventCursor(SECRET, 900);
    }

    @Test
    @Story("Курсоры событий")
    @DisplayName("Лимит вне диапазона 1..100 отклоняется")
    @Severity(SeverityLevel.NORMAL)
    void rejectsInvalidLimit() {
        for (int limit : new int[]{0, -1, 101}) {
            ApiException exception = assertThrows(
                    ApiException.class,
                    () -> cursor.decode(null, "scope", limit)
            );
            assertEquals(HttpStatus.BAD_REQUEST, exception.status());
            assertEquals("INVALID_REQUEST", exception.code());
        }
        assertNull(cursor.decode(null, "scope", 1));
        assertNull(cursor.decode(null, "scope", 100));
    }

    @Test
    @Story("Курсоры событий")
    @DisplayName("Курсор генерируется для следующей страницы и декодируется обратно")
    @Severity(SeverityLevel.CRITICAL)
    void generatesAndDecodesNextPageCursor() {
        Entry first = entry(1);
        Entry second = entry(2);
        Entry third = entry(3);

        EventCursor.Page<Entry> page = cursor.page(List.of(first, second, third), 2, "scope");

        assertEquals(List.of(first, second), page.items());
        assertNotNull(page.nextCursor());
        EventCursor.Position position = cursor.decode(page.nextCursor(), "scope", 2);
        assertEquals(second.timestamp(), position.time());
        assertEquals(second.id(), position.id());
    }

    @Test
    @Story("Курсоры событий")
    @DisplayName("Страница без превышения лимита не содержит курсора")
    @Severity(SeverityLevel.NORMAL)
    void returnsPageWithoutCursorWhenRowsFit() {
        List<Entry> rows = List.of(entry(1), entry(2));

        EventCursor.Page<Entry> page = cursor.page(rows, 2, "scope");

        assertEquals(rows, page.items());
        assertNull(page.nextCursor());
    }

    @Test
    @Story("Курсоры событий")
    @DisplayName("Слишком длинный курсор отклоняется")
    @Severity(SeverityLevel.NORMAL)
    void rejectsOversizedCursor() {
        ApiException exception = assertThrows(
                ApiException.class,
                () -> cursor.decode("a".repeat(513), "scope", 50)
        );

        assertEquals(HttpStatus.BAD_REQUEST, exception.status());
        assertEquals("INVALID_REQUEST", exception.code());
    }

    @Test
    @Story("Курсоры событий")
    @DisplayName("Курсор без двух частей или с неверной подписью отклоняется")
    @Severity(SeverityLevel.NORMAL)
    void rejectsMalformedOrUnsignedCursor() {
        assertThrows(
                ApiException.class,
                () -> cursor.decode("no-dot", "scope", 50)
        );
        assertThrows(
                ApiException.class,
                () -> cursor.decode("a.b.c", "scope", 50)
        );
        String wrongScope = signedCursor("payload", "other-scope", 50);
        assertThrows(
                ApiException.class,
                () -> cursor.decode(wrongScope, "scope", 50)
        );
    }

    @Test
    @Story("Курсоры событий")
    @DisplayName("Курсор с корректной подписью, но неверным количеством полей отклоняется")
    @Severity(SeverityLevel.NORMAL)
    void rejectsCursorWithWrongPayloadShape() {
        String invalidPayload = signedCursor("one/two", "scope", 50);

        ApiException exception = assertThrows(
                ApiException.class,
                () -> cursor.decode(invalidPayload, "scope", 50)
        );

        assertEquals(HttpStatus.BAD_REQUEST, exception.status());
        assertEquals("INVALID_REQUEST", exception.code());
    }

    @Test
    @Story("Курсоры событий")
    @DisplayName("Просроченный курсор возвращает 410 CURSOR_EXPIRED")
    @Severity(SeverityLevel.NORMAL)
    void rejectsExpiredCursor() {
        long expired = Instant.now().getEpochSecond() - 1;
        String expiredCursor = signedCursor(
                "2026-11-01T00:00:00Z/" + UUID.randomUUID() + "/" + expired,
                "scope",
                50
        );

        ApiException exception = assertThrows(
                ApiException.class,
                () -> cursor.decode(expiredCursor, "scope", 50)
        );

        assertEquals(HttpStatus.GONE, exception.status());
        assertEquals("CURSOR_EXPIRED", exception.code());
    }

    @Test
    @Story("Курсоры событий")
    @DisplayName("Ошибка инициализации HMAC преобразуется в IllegalStateException")
    @Severity(SeverityLevel.NORMAL)
    void wrapsMacInitializationFailure() {
        try (var mac = mockStatic(Mac.class)) {
            mac.when(() -> Mac.getInstance("HmacSHA256"))
                    .thenThrow(new NoSuchAlgorithmException("unavailable"));

            assertThrows(
                    IllegalStateException.class,
                    () -> cursor.decode("a.b", "scope", 50)
            );
        }
    }

    private static Entry entry(int index) {
        return new Entry() {
            @Override
            public UUID id() {
                return UUID.fromString("00000000-0000-0000-0000-00000000000" + index);
            }

            @Override
            public OffsetDateTime timestamp() {
                return OffsetDateTime.of(
                        2026, 11, index, 12, 0, 0, 0, ZoneOffset.UTC
                );
            }
        };
    }

    private static String signedCursor(String payload, String scope, int limit) {
        Base64.Encoder encoder = Base64.getUrlEncoder().withoutPadding();
        String encoded = encoder.encodeToString(payload.getBytes(StandardCharsets.UTF_8));
        String signed = "event-page/" + scope + "/" + limit + "/" + encoded;
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(SECRET_BYTES, "HmacSHA256"));
            byte[] signature = mac.doFinal(signed.getBytes(StandardCharsets.UTF_8));
            return encoded + "." + encoder.encodeToString(signature);
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }
}
