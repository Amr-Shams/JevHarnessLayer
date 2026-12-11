package com.jevharness.spring;

import com.jevharness.core.contract.ContextItemSpec;
import com.jevharness.core.contract.DecisionRequest;
import com.jevharness.core.contract.InstructionSpec;
import com.jevharness.core.contract.ModelTier;
import com.jevharness.core.contract.ProviderMeta;
import com.jevharness.core.contract.RawTurnDecision;
import com.jevharness.core.contract.ToolSpec;
import com.jevharness.core.provider.DecisionProvider;
import org.springframework.ai.decision.DecisionModel;
import org.springframework.ai.decision.DecisionPrompt;
import org.springframework.ai.decision.DecisionResponse;
import org.springframework.ai.decision.question.ChoiceQuestion;
import org.springframework.ai.decision.question.YesNoQuestion;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Isolated adapter wrapping Spring AI 2.1's {@link DecisionModel}
 * (from {@code spring-ai-starter-model-systemone}).
 *
 * <p>All Spring AI decision types stay inside this single class so upstream
 * API changes only touch one file. Configure the underlying {@link DecisionModel}
 * with {@code ObservationRegistry.NOOP} to avoid double-counting decision spans
 * alongside {@code DecisionTelemetry}.
 */
public final class SpringAiJevDecisionAdapter implements DecisionProvider {

    private static final String TOOL_PREFIX = "tool:";
    private static final String INSTR_PREFIX = "instr:";
    private static final String CTX_PREFIX = "ctx:";
    private static final String TIER_KEY = "model_tier";

    private final DecisionModel decisionModel;
    private final String fallbackModelName;

    public SpringAiJevDecisionAdapter(DecisionModel decisionModel, String fallbackModelName) {
        this.decisionModel = Objects.requireNonNull(decisionModel, "decisionModel must not be null");
        this.fallbackModelName = fallbackModelName == null ? "jev" : fallbackModelName;
    }

    @Override
    public RawTurnDecision evaluate(DecisionRequest request) {
        long startNanos = System.nanoTime();
        try {
            DecisionPrompt.Builder promptBuilder = DecisionPrompt.builder()
                    .text(request.userPrompt());

            for (ToolSpec tool : request.authorizedTools()) {
                promptBuilder.question(
                        TOOL_PREFIX + tool.name(),
                        YesNoQuestion.of("Is tool '" + tool.name() + "' needed? " + tool.description())
                );
            }

            for (InstructionSpec instr : request.availableInstructions()) {
                promptBuilder.question(
                        INSTR_PREFIX + instr.id(),
                        YesNoQuestion.of("Is instruction '" + instr.id() + "' needed? " + instr.description())
                );
            }

            for (ContextItemSpec ctx : request.contextItems()) {
                promptBuilder.question(
                        CTX_PREFIX + ctx.id(),
                        YesNoQuestion.of("Is " + ctx.kind() + " context '" + ctx.id() + "' needed? " + ctx.description())
                );
            }

            promptBuilder.question(
                    TIER_KEY,
                    ChoiceQuestion.of(
                            "Which model tier is best suited for this request?",
                            ModelTier.FAST.name(),
                            ModelTier.BALANCED.name(),
                            ModelTier.FRONTIER.name()
                    )
            );

            DecisionResponse response = decisionModel.call(promptBuilder.build());
            long latencyMs = (System.nanoTime() - startNanos) / 1_000_000L;

            Map<String, Double> toolScores = new HashMap<>();
            for (ToolSpec tool : request.authorizedTools()) {
                var answer = response.getYesNo(TOOL_PREFIX + tool.name());
                toolScores.put(tool.name(), answer.getProbability());
            }

            Map<String, Double> instrScores = new HashMap<>();
            for (InstructionSpec instr : request.availableInstructions()) {
                var answer = response.getYesNo(INSTR_PREFIX + instr.id());
                instrScores.put(instr.id(), answer.getProbability());
            }

            Map<String, Double> contextScores = new HashMap<>();
            for (ContextItemSpec ctx : request.contextItems()) {
                var answer = response.getYesNo(CTX_PREFIX + ctx.id());
                contextScores.put(ctx.id(), answer.getProbability());
            }

            Map<ModelTier, Double> tierScores = new EnumMap<>(ModelTier.class);
            var choice = response.getChoice(TIER_KEY);
            try {
                ModelTier chosen = ModelTier.valueOf(choice.getValue());
                tierScores.put(chosen, 1.0);
            } catch (IllegalArgumentException ignored) {
                // PolicyValidator will fall back to PolicyConfig.fallbackTier()
            }

            String modelName = fallbackModelName;
            int inputTokens = 0;
            int outputTokens = 0;
            if (response.getMetadata().getModel() != null) {
                modelName = response.getMetadata().getModel();
            }
            var usage = response.getMetadata().getUsage();
            usage.getPromptTokens();
            inputTokens = usage.getPromptTokens();
            outputTokens = usage.getCompletionTokens();

            return new RawTurnDecision(
                    ProviderMeta.ok(modelName, latencyMs, inputTokens, outputTokens),
                    toolScores,
                    tierScores,
                    instrScores,
                    contextScores
            );
        } catch (Exception ex) {
            long latencyMs = (System.nanoTime() - startNanos) / 1_000_000L;
            return RawTurnDecision.failure(
                    ProviderMeta.Status.ERROR,
                    fallbackModelName,
                    latencyMs,
                    ex.getMessage()
            );
        }
    }
}
