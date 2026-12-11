package com.jevharness.core.contract;

import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Plain-JSON request envelope for a batched turn decision
 * (context visibility, tool disclosure, model tier, conditional instructions).
 */
public record DecisionRequest(
        String runId,
        String sessionId,
        String taskId,
        int turnIndex,
        String userPrompt,
        Set<String> sessionActiveTools,
        int toolTokenBudget,
        List<ToolSpec> authorizedTools,
        List<InstructionSpec> availableInstructions,
        int instructionTokenBudget,
        List<ContextItemSpec> contextItems,
        int contextTokenBudget
) {
    public DecisionRequest {
        Objects.requireNonNull(runId, "runId must not be null");
        Objects.requireNonNull(sessionId, "sessionId must not be null");
        Objects.requireNonNull(taskId, "taskId must not be null");
        userPrompt = userPrompt == null ? "" : userPrompt;
        sessionActiveTools = sessionActiveTools == null ? Set.of() : Set.copyOf(sessionActiveTools);
        authorizedTools = authorizedTools == null ? List.of() : List.copyOf(authorizedTools);
        availableInstructions = availableInstructions == null ? List.of() : List.copyOf(availableInstructions);
        contextItems = contextItems == null ? List.of() : List.copyOf(contextItems);
    }

    public DecisionRequest(
            String runId,
            String sessionId,
            String taskId,
            int turnIndex,
            String userPrompt,
            Set<String> sessionActiveTools,
            int toolTokenBudget,
            List<ToolSpec> authorizedTools
    ) {
        this(runId, sessionId, taskId, turnIndex, userPrompt, sessionActiveTools,
                toolTokenBudget, authorizedTools, List.of(), 0, List.of(), 0);
    }

    public DecisionRequest(
            String runId,
            String sessionId,
            String taskId,
            int turnIndex,
            String userPrompt,
            Set<String> sessionActiveTools,
            int toolTokenBudget,
            List<ToolSpec> authorizedTools,
            List<InstructionSpec> availableInstructions,
            int instructionTokenBudget
    ) {
        this(runId, sessionId, taskId, turnIndex, userPrompt, sessionActiveTools,
                toolTokenBudget, authorizedTools, availableInstructions, instructionTokenBudget,
                List.of(), 0);
    }
}
