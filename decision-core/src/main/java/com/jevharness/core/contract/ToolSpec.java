package com.jevharness.core.contract;

import java.util.Objects;


public record ToolSpec(
        String name,
        String description,
        int estimatedSchemaTokens,
        boolean mandatory
) {
    public ToolSpec {
        Objects.requireNonNull(name, "name must not be null");
        description = description == null ? "" : description;
        if (estimatedSchemaTokens < 0) {
            throw new IllegalArgumentException("estimatedSchemaTokens must be >= 0");
        }
    }
}
