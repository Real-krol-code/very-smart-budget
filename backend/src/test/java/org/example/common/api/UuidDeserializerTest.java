package org.example.common.api;

import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import io.qameta.allure.Story;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.core.JacksonException;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.annotation.JsonDeserialize;
import tools.jackson.databind.json.JsonMapper;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Epic("Общие компоненты")
@Feature("Десериализация UUID")
class UuidDeserializerTest {

    private final JsonMapper json = JsonMapper.builder().build();

    @Test
    @Story("Десериализация UUID")
    @DisplayName("UUID в каноническом формате и в верхнем регистре успешно читается")
    @Severity(SeverityLevel.CRITICAL)
    void readsValidUuid() {
        UUID value = UUID.randomUUID();
        Holder lower = json.readValue(
                "{\"id\":\"" + value + "\"}",
                Holder.class
        );
        Holder upper = json.readValue(
                "{\"id\":\"" + value.toString().toUpperCase() + "\"}",
                Holder.class
        );

        assertEquals(value, lower.id());
        assertEquals(value, upper.id());
    }

    @Test
    @Story("Десериализация UUID")
    @DisplayName("Строка не в формате UUID отклоняется")
    @Severity(SeverityLevel.NORMAL)
    void rejectsMalformedUuid() {
        assertThrows(
                JacksonException.class,
                () -> json.readValue("{\"id\":\"bad-uuid\"}", Holder.class)
        );
        assertThrows(
                JacksonException.class,
                () -> json.readValue(
                        "{\"id\":\"AAAAAAAAAAAAAAAAAAAAAA==\"}",
                        Holder.class
                )
        );
    }

    @Test
    @Story("Десериализация UUID")
    @DisplayName("Нестроковый токен отклоняется")
    @Severity(SeverityLevel.NORMAL)
    void rejectsNonStringToken() {
        assertThrows(
                JacksonException.class,
                () -> json.readValue("{\"id\":123}", Holder.class)
        );
    }

    @Test
    @Story("Десериализация UUID")
    @DisplayName("Некорректный ввод передаётся в контекст десериализации как ошибка формата UUID")
    @Severity(SeverityLevel.NORMAL)
    void reportsInputMismatchToContext() {
        UuidDeserializer deserializer = new UuidDeserializer();
        JsonParser parser = mock(JsonParser.class);
        when(parser.hasToken(JsonToken.VALUE_STRING)).thenReturn(true);
        when(parser.getString()).thenReturn("bad-uuid");
        DeserializationContext context = mock(DeserializationContext.class);
        UUID fallback = UUID.randomUUID();
        when(context.reportInputMismatch(eq(UUID.class), anyString(), any(Object[].class)))
                .thenReturn(fallback);

        UUID result = deserializer.deserialize(parser, context);

        assertSame(fallback, result);
        verify(context).reportInputMismatch(
                eq(UUID.class),
                eq("Некорректный формат UUID"),
                any(Object[].class)
        );
    }

    record Holder(@JsonDeserialize(using = UuidDeserializer.class) UUID id) {
    }
}
