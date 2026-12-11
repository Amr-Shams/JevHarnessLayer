package com.jevharness.core.contract;

import java.util.Objects;

/**
 * Inert metadata describing a slice of history, memory, tool result, or retrieved document (Contract A).
 */
public record ContextItemSpec(
        String id,
        Kind kind,
        String description,
        int fullTokens,
        int summaryTokens,
        boolean mandatory
) {
    public enum Kind {
        HISTORY,
        MEMORY,
        TOOL_RESULT,
        DOCUMENT
    }

    public ContextItemSpec {
        Objects.requireNonNull(id, "id must not be null");
        Objects.requireNonNull(kind, "kind must not be null");
        description = description == null ? "" : description;
        if (fullTokens < 0 || summaryTokens < 0) {
            throw new IllegalArgumentException("token estimates must be >= 0");
        }
    }
}
