package com.jevharness.core.contract;

import java.util.Map;
import java.util.Objects;

/**
 * Unvalidated batched output from a {@code DecisionProvider}.
 */
public record RawTurnDecision(
        ProviderMeta meta,
        Map<String, Double> toolScores,
        Map<ModelTier, Double> tierScores,
        Map<String, Double> instructionScores
) {
    public RawTurnDecision {
        Objects.requireNonNull(meta, "meta must not be null");
        toolScores = toolScores == null ? Map.of() : Map.copyOf(toolScores);
        tierScores = tierScores == null ? Map.of() : Map.copyOf(tierScores);
        instructionScores = instructionScores == null ? Map.of() : Map.copyOf(instructionScores);
    }

    public static RawTurnDecision failure(ProviderMeta.Status status, String modelName, long latencyMs, String reason) {
        return new RawTurnDecision(ProviderMeta.failure(status, modelName, latencyMs, reason), Map.of(), Map.of(), Map.of());
    }
}
