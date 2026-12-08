package com.jevharness.benchmark.variant;

import com.jevharness.benchmark.runner.BenchmarkTask;
import com.jevharness.core.contract.InstructionSpec;
import com.jevharness.core.contract.ModelTier;
import com.jevharness.core.contract.ToolSpec;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.metadata.Usage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.ai.tool.ToolCallback;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * Live {@link ModelTurnClient} backed by Spring AI {@link ChatClient}s per {@link ModelTier}.
 */
public final class SpringAiModelTurnClient implements ModelTurnClient {

    private final Map<ModelTier, ChatClient> clientsByTier;
    private final Map<String, ToolCallback> toolRegistry;
    private final Map<ModelTier, TierPricing> pricingByTier;

    public SpringAiModelTurnClient(
            Map<ModelTier, ChatClient> clientsByTier,
            Map<String, ToolCallback> toolRegistry,
            Map<ModelTier, TierPricing> pricingByTier
    ) {
        this.clientsByTier = Map.copyOf(Objects.requireNonNull(clientsByTier));
        this.toolRegistry = Map.copyOf(Objects.requireNonNull(toolRegistry));
        this.pricingByTier = Map.copyOf(Objects.requireNonNull(pricingByTier));
    }

    @Override
    public TurnExecutionOutcome execute(
            VariantType variant,
            BenchmarkTask task,
            int trialIndex,
            ModelTier tier,
            List<ToolSpec> exposedTools,
            List<InstructionSpec> exposedInstructions
    ) {
        ChatClient client = clientsByTier.getOrDefault(tier, clientsByTier.values().iterator().next());
        List<ToolCallback> callbacks = exposedTools.stream()
                .map(t -> toolRegistry.get(t.name()))
                .filter(Objects::nonNull)
                .toList();

        String systemText = exposedInstructions.isEmpty()
                ? "You are a helpful assistant."
                : exposedInstructions.stream()
                        .map(i -> i.id() + ": " + i.description())
                        .collect(Collectors.joining("\n"));

        long startNanos = System.nanoTime();
        ChatResponse response = client.prompt()
                .system(systemText)
                .user(task.userPrompt())
                .options(ToolCallingChatOptions.builder().toolCallbacks(callbacks))
                .call()
                .chatResponse();
        long latencyMs = (System.nanoTime() - startNanos) / 1_000_000L;

        int promptTokens = 0;
        int outputTokens = 0;
        if (response != null) {
            Usage usage = response.getMetadata().getUsage();
            promptTokens = usage.getPromptTokens();
            outputTokens = usage.getCompletionTokens();
        }

        TierPricing pricing = pricingByTier.getOrDefault(tier, new TierPricing(0.28, 0.42));
        double costUsd = (promptTokens * pricing.inputPer1M() + outputTokens * pricing.outputPer1M()) / 1_000_000.0;

        boolean hasContent = response != null && response.getResult() != null;

        return new TurnExecutionOutcome(
                hasContent,
                costUsd,
                0,
                promptTokens,
                outputTokens,
                latencyMs,
                0,
                0
        );
    }

    public record TierPricing(double inputPer1M, double outputPer1M) {
    }
}
