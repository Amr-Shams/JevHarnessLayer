package com.jevharness.core.contract;

import java.util.Map;
import java.util.Objects;

/**
 * Unvalidated output from a {@code DecisionProvider} before policy rules are applied.
 */
public record RawToolDecision(
        Status status,
        Map<String, Double> toolScores,
        String modelName,
        long latencyMs,
        int inputTokens,
        int outputTokens,
        String errorReason
) {
    public enum Status {
        OK,
        TIMEOUT,
        ERROR,
        REFUSAL
    }

    public RawToolDecision {
        Objects.requireNonNull(status, "status must not be null");
        toolScores = toolScores == null ? Map.of() : Map.copyOf(toolScores);
        modelName = modelName == null ? "unknown" : modelName;
    }

    public static RawToolDecision failure(Status status, String modelName, long latencyMs, String reason) {
        if (status == Status.OK) {
            throw new IllegalArgumentException("Failure status cannot be OK");
        }
        return new RawToolDecision(status, Map.of(), modelName, latencyMs, 0, 0, reason);
    }
}
