package org.example.transaction.api;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import org.example.common.api.UuidDeserializer;
import tools.jackson.databind.annotation.JsonDeserialize;

import java.util.UUID;

public record ChangeCategoryRequest(
        @NotNull @JsonDeserialize(using = UuidDeserializer.class) UUID categoryId,
        @NotNull @Positive Long version
) {
}
