package com.jevharness.core.contract;

import java.util.Objects;

/**
 * A context item paired with its validated {@link VisibilityLevel} and allocated token cost.
 */
public record SelectedContextItem(
        ContextItemSpec item,
        VisibilityLevel level,
        int allocatedTokens
) {
    public SelectedContextItem {
        Objects.requireNonNull(item, "item must not be null");
        Objects.requireNonNull(level, "level must not be null");
    }
}
