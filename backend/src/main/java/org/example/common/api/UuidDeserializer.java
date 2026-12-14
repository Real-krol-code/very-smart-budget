package org.example.common.api;

import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.ValueDeserializer;

import java.util.UUID;
import java.util.regex.Pattern;

public class UuidDeserializer extends ValueDeserializer<UUID> {
    private static final Pattern FORMAT =
            Pattern.compile("(?i)[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}");

    @Override
    public UUID deserialize(JsonParser parser, DeserializationContext context) {
        if (!parser.hasToken(JsonToken.VALUE_STRING) || !FORMAT.matcher(parser.getString()).matches()) {
            return context.reportInputMismatch(UUID.class, "Некорректный формат UUID");
        }
        return UUID.fromString(parser.getString());
    }
}
