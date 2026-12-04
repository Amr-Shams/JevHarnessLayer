package com.jevharness.core.contract;

import java.util.List;
import java.util.Set;

/**
 * Deterministic result of {@code PolicyValidator} applied to a {@link RawToolDecision}.
 */
public record ValidatedToolPlan(
        List<ToolSpec> selectedTools,
        Set<String> addedByFallback,
        Set<String> droppedByBudget,
        String fallbackReason
) {
    public ValidatedToolPlan {
        selectedTools = selectedTools == null ? List.of() : List.copyOf(selectedTools);
        addedByFallback = addedByFallback == null ? Set.of() : Set.copyOf(addedByFallback);
        droppedByBudget = droppedByBudget == null ? Set.of() : Set.copyOf(droppedByBudget);
    }
}
