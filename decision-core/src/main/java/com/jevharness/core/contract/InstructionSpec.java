package com.jevharness.core.contract;

import java.util.Objects;

/**
 * Inert metadata describing a conditional instruction block (Contract D).
 */
public record InstructionSpec(
        String id,
        String description,
        int estimatedTokens,
        boolean mandatory
) {
    public InstructionSpec {
        Objects.requireNonNull(id, "id must not be null");
        description = description == null ? "" : description;
        if (estimatedTokens < 0) {
            throw new IllegalArgumentException("estimatedTokens must be >= 0");
        }
    }
}
