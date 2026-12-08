package com.jevharness.benchmark.runner;

import com.jevharness.benchmark.variant.VariantType;
import com.jevharness.core.contract.ModelTier;

import java.time.Instant;
import java.util.List;

/**
 * Recorded outcome and token/cost/latency metrics for one trial of a {@link BenchmarkTask}.
 */
public record TrialResult(
        String runId,
        String taskId,
        int trialIndex,
        VariantType variant,
        Instant timestamp,
        boolean success,
        double costUsd,
        int cachedInputTokens,
        int uncachedInputTokens,
        int outputTokens,
        long latencyMs,
        int missedTools,
        int permissionViolations,
        ModelTier modelTierUsed,
        List<String> selectedTools
) {
}
