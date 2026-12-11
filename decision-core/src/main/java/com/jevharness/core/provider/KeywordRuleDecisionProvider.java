package com.jevharness.core.provider;

import com.jevharness.core.contract.ContextItemSpec;
import com.jevharness.core.contract.DecisionRequest;
import com.jevharness.core.contract.InstructionSpec;
import com.jevharness.core.contract.ModelTier;
import com.jevharness.core.contract.ProviderMeta;
import com.jevharness.core.contract.RawTurnDecision;
import com.jevharness.core.contract.ToolSpec;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Zero-key offline baseline provider using simple keyword overlap for tools,
 * instructions, context items, and prompt heuristics for model tiering.
 */
public final class KeywordRuleDecisionProvider implements DecisionProvider {

    private static final String MODEL_NAME = "keyword-rule-v1";

    @Override
    public RawTurnDecision evaluate(DecisionRequest request) {
        long startNanos = System.nanoTime();
        String prompt = request.userPrompt().toLowerCase(Locale.ROOT);

        Map<String, Double> toolScores = new HashMap<>();
        for (ToolSpec tool : request.authorizedTools()) {
            toolScores.put(tool.name(), scoreText(prompt, tool.name(), tool.description()));
        }

        Map<String, Double> instructionScores = new HashMap<>();
        for (InstructionSpec instr : request.availableInstructions()) {
            instructionScores.put(instr.id(), scoreText(prompt, instr.id(), instr.description()));
        }

        Map<String, Double> contextScores = new HashMap<>();
        for (ContextItemSpec item : request.contextItems()) {
            contextScores.put(item.id(), scoreText(prompt, item.id(), item.description()));
        }

        Map<ModelTier, Double> tierScores = scoreTiers(prompt, request.authorizedTools().size());

        long latencyMs = (System.nanoTime() - startNanos) / 1_000_000L;
        return new RawTurnDecision(
                ProviderMeta.ok(MODEL_NAME, latencyMs, 0, 0),
                toolScores,
                tierScores,
                instructionScores,
                contextScores
        );
    }

    private Map<ModelTier, Double> scoreTiers(String promptLower, int toolCount) {
        Map<ModelTier, Double> tiers = new EnumMap<>(ModelTier.class);
        boolean complex = promptLower.length() > 300
                || promptLower.contains("compare")
                || promptLower.contains("analyze")
                || toolCount > 8;
        tiers.put(ModelTier.FAST, complex ? 0.2 : 0.85);
        tiers.put(ModelTier.BALANCED, complex ? 0.8 : 0.5);
        tiers.put(ModelTier.FRONTIER, complex ? 0.6 : 0.15);
        return tiers;
    }

    private double scoreText(String promptLower, String id, String description) {
        String nameLower = id.toLowerCase(Locale.ROOT).replace('_', ' ');
        if (promptLower.contains(nameLower)) {
            return 1.0;
        }
        String[] tokens = (nameLower + " " + description.toLowerCase(Locale.ROOT)).split("\\W+");
        int matches = 0;
        int candidates = 0;
        for (String token : tokens) {
            if (token.length() < 4) {
                continue;
            }
            candidates++;
            if (promptLower.contains(token)) {
                matches++;
            }
        }
        return candidates == 0 ? 0.0 : Math.min(1.0, (double) matches / Math.min(candidates, 3));
    }
}
