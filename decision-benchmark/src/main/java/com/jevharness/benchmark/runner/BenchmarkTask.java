package com.jevharness.benchmark.runner;

import com.jevharness.core.contract.InstructionSpec;
import com.jevharness.core.contract.ToolSpec;

import java.util.List;
import java.util.Set;

/**
 * A single benchmark task definition with expected tools and authorization scope.
 */
public record BenchmarkTask(
        String taskId,
        String userPrompt,
        List<ToolSpec> allTools,
        Set<String> authorizedTools,
        Set<String> expectedTools,
        List<InstructionSpec> availableInstructions,
        int toolTokenBudget,
        int instructionTokenBudget
) {
}
