package com.jevharness.benchmark.variant;

import com.jevharness.benchmark.runner.BenchmarkTask;
import com.jevharness.core.contract.InstructionSpec;
import com.jevharness.core.contract.ModelTier;
import com.jevharness.core.contract.ToolSpec;

import java.util.List;

/**
 * Abstraction over the downstream LLM execution for a benchmark turn
 * (backed by Spring AI {@code ChatClient} in live runs or a deterministic stub in offline tests).
 */
@FunctionalInterface
public interface ModelTurnClient {

    TurnExecutionOutcome execute(
            VariantType variant,
            BenchmarkTask task,
            int trialIndex,
            ModelTier tier,
            List<ToolSpec> exposedTools,
            List<InstructionSpec> exposedInstructions
    );

    record TurnExecutionOutcome(
            boolean success,
            double costUsd,
            int cachedInputTokens,
            int uncachedInputTokens,
            int outputTokens,
            long latencyMs,
            int missedTools,
            int permissionViolations
    ) {
    }
}
