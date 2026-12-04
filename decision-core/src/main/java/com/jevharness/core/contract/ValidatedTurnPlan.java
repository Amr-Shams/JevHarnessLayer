package com.jevharness.core.contract;

import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Validated batched plan across tool disclosure, model routing, and conditional instructions.
 */
public record ValidatedTurnPlan(
        ValidatedToolPlan toolPlan,
        ModelTier selectedTier,
        String tierFallbackReason,
        List<InstructionSpec> selectedInstructions,
        Set<String> droppedInstructionsByBudget,
        String instructionFallbackReason
) {
    public ValidatedTurnPlan {
        Objects.requireNonNull(toolPlan, "toolPlan must not be null");
        Objects.requireNonNull(selectedTier, "selectedTier must not be null");
        selectedInstructions = selectedInstructions == null ? List.of() : List.copyOf(selectedInstructions);
        droppedInstructionsByBudget = droppedInstructionsByBudget == null ? Set.of() : Set.copyOf(droppedInstructionsByBudget);
    }
}
