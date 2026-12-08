package com.jevharness.benchmark.runner;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.jevharness.benchmark.variant.ModelTurnClient;
import com.jevharness.benchmark.variant.VariantType;
import com.jevharness.core.contract.InstructionSpec;
import com.jevharness.core.contract.ModelTier;
import com.jevharness.core.contract.ToolSpec;
import com.jevharness.core.contract.ValidatedTurnPlan;
import com.jevharness.core.policy.PolicyConfig;
import com.jevharness.core.policy.PolicyValidator;
import com.jevharness.core.provider.DecisionProvider;
import com.jevharness.core.session.SessionToolState;
import com.jevharness.core.telemetry.DecisionTelemetry;
import com.jevharness.core.telemetry.JsonlLedgerStore;
import com.jevharness.spring.DecisionRoutingAdvisor;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Executes Variants A, B, and C across a suite of {@link BenchmarkTask}s for N trials each,
 * writing trial metrics to {@code runs.jsonl} and decision ledger entries to {@code decisions.jsonl}.
 */
public final class BenchmarkRunner {

    private final DecisionProvider decisionProvider;
    private final PolicyConfig policyConfig;
    private final DecisionTelemetry telemetry;
    private final ModelTurnClient modelClient;
    private final ObjectMapper mapper;

    public BenchmarkRunner(
            DecisionProvider decisionProvider,
            PolicyConfig policyConfig,
            DecisionTelemetry telemetry,
            ModelTurnClient modelClient
    ) {
        this.decisionProvider = decisionProvider;
        this.policyConfig = policyConfig;
        this.telemetry = telemetry;
        this.modelClient = modelClient;
        this.mapper = new ObjectMapper()
                .findAndRegisterModules()
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
    }

    public List<TrialResult> run(
            List<BenchmarkTask> tasks,
            int trialsPerTask,
            Path outputDir
    ) {
        String runId = "run-" + UUID.randomUUID().toString().substring(0, 8);
        Path runsFile = outputDir.resolve("runs.jsonl");
        JsonlLedgerStore ledgerStore = new JsonlLedgerStore(outputDir.resolve("decisions.jsonl"));
        List<TrialResult> results = new ArrayList<>();

        for (BenchmarkTask task : tasks) {
            for (int trial = 0; trial < trialsPerTask; trial++) {
                for (VariantType variant : VariantType.values()) {
                    TrialResult result = executeTrial(runId, task, trial, variant, ledgerStore);
                    results.add(result);
                    appendRun(runsFile, result);
                }
            }
        }
        return results;
    }

    private TrialResult executeTrial(
            String runId,
            BenchmarkTask task,
            int trialIndex,
            VariantType variant,
            JsonlLedgerStore ledgerStore
    ) {
        List<ToolSpec> authorized = task.allTools().stream()
                .filter(t -> task.authorizedTools().contains(t.name()))
                .toList();

        List<ToolSpec> exposedTools;
        List<InstructionSpec> exposedInstructions;
        ModelTier tier;

        switch (variant) {
            case A_ALL_TOOLS -> {
                exposedTools = authorized;
                exposedInstructions = task.availableInstructions();
                tier = ModelTier.FRONTIER;
            }
            case B_TOOL_SEARCH -> {
                // Baseline Variant B: all authorized tools exposed via search index, balanced tier.
                exposedTools = authorized;
                exposedInstructions = task.availableInstructions();
                tier = ModelTier.BALANCED;
            }
            case C_JEV_HARNESS -> {
                String sessionId = runId + "-" + task.taskId() + "-" + trialIndex;
                DecisionRoutingAdvisor advisor = new DecisionRoutingAdvisor(
                        decisionProvider,
                        new PolicyValidator(),
                        policyConfig,
                        new SessionToolState(),
                        telemetry,
                        ledgerStore
                );
                ValidatedTurnPlan plan = advisor.routeTurn(
                        runId, sessionId, task.taskId(), 0, task.userPrompt(),
                        task.toolTokenBudget(), task.allTools(), task.authorizedTools(),
                        task.availableInstructions(), task.instructionTokenBudget()
                );
                exposedTools = plan.toolPlan().selectedTools();
                exposedInstructions = plan.selectedInstructions();
                tier = plan.selectedTier();
            }
            default -> throw new IllegalStateException("Unexpected variant: " + variant);
        }

        ModelTurnClient.TurnExecutionOutcome outcome = modelClient.execute(
                variant, task, trialIndex, tier, exposedTools, exposedInstructions
        );

        return new TrialResult(
                runId,
                task.taskId(),
                trialIndex,
                variant,
                Instant.now(),
                outcome.success(),
                outcome.costUsd(),
                outcome.cachedInputTokens(),
                outcome.uncachedInputTokens(),
                outcome.outputTokens(),
                outcome.latencyMs(),
                outcome.missedTools(),
                outcome.permissionViolations(),
                tier,
                exposedTools.stream().map(ToolSpec::name).toList()
        );
    }

    private void appendRun(Path runsFile, TrialResult result) {
        try {
            if (runsFile.getParent() != null) {
                Files.createDirectories(runsFile.getParent());
            }
            String line = mapper.writeValueAsString(result) + System.lineSeparator();
            Files.writeString(
                    runsFile,
                    line,
                    StandardOpenOption.CREATE,
                    StandardOpenOption.WRITE,
                    StandardOpenOption.APPEND
            );
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to append trial result", e);
        }
    }
}
