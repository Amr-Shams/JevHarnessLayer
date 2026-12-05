package com.jevharness.core.policy;

import com.jevharness.core.contract.DecisionRequest;
import com.jevharness.core.contract.InstructionSpec;
import com.jevharness.core.contract.ModelTier;
import com.jevharness.core.contract.ProviderMeta;
import com.jevharness.core.contract.RawTurnDecision;
import com.jevharness.core.contract.ToolSpec;
import com.jevharness.core.contract.ValidatedToolPlan;
import com.jevharness.core.contract.ValidatedTurnPlan;

import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Applies deterministic safety, fail-open fallback, cache-stickiness, and budget rules
 * across all batched contracts in a {@link RawTurnDecision}.
 */
public final class PolicyValidator {

    public ValidatedTurnPlan validate(
            DecisionRequest request,
            RawTurnDecision raw,
            PolicyConfig config
    ) {
        ProviderMeta meta = raw.meta();
        if (meta.status() != ProviderMeta.Status.OK) {
            String reason = meta.status().name()
                    + (meta.errorReason() != null ? ": " + meta.errorReason() : "");
            Set<String> allToolNames = new LinkedHashSet<>();
            request.authorizedTools().forEach(t -> allToolNames.add(t.name()));
            ValidatedToolPlan toolPlan = new ValidatedToolPlan(
                    request.authorizedTools(), allToolNames, Set.of(), reason
            );
            return new ValidatedTurnPlan(
                    toolPlan,
                    config.fallbackTier(),
                    reason,
                    request.availableInstructions(),
                    Set.of(),
                    reason
            );
        }

        Set<String> stickyTools = config.monotonicCacheEnabled()
                ? request.sessionActiveTools()
                : Set.of();

        BudgetedSelector.SelectionResult<ToolSpec> toolSelection = BudgetedSelector.select(
                request.authorizedTools(),
                raw.toolScores(),
                stickyTools,
                config.lowThreshold(),
                request.toolTokenBudget(),
                ToolSpec::name,
                ToolSpec::mandatory,
                ToolSpec::estimatedSchemaTokens
        );
        ValidatedToolPlan toolPlan = new ValidatedToolPlan(
                toolSelection.selected(),
                toolSelection.addedByFallback(),
                toolSelection.droppedByBudget(),
                null
        );

        TierResult tierResult = selectTier(raw.tierScores(), config);

        BudgetedSelector.SelectionResult<InstructionSpec> instrSelection = BudgetedSelector.select(
                request.availableInstructions(),
                raw.instructionScores(),
                Set.of(),
                config.lowThreshold(),
                request.instructionTokenBudget(),
                InstructionSpec::id,
                InstructionSpec::mandatory,
                InstructionSpec::estimatedTokens
        );

        return new ValidatedTurnPlan(
                toolPlan,
                tierResult.tier(),
                tierResult.fallbackReason(),
                instrSelection.selected(),
                instrSelection.droppedByBudget(),
                null
        );
    }

    private TierResult selectTier(Map<ModelTier, Double> tierScores, PolicyConfig config) {
        if (tierScores.isEmpty()) {
            return new TierResult(config.fallbackTier(), "missing_tier_scores");
        }
        return tierScores.entrySet().stream()
                .filter(e -> e.getValue() != null && !Double.isNaN(e.getValue())
                        && e.getValue() >= 0.0 && e.getValue() <= 1.0)
                .max(Comparator.comparingDouble(Map.Entry::getValue))
                .filter(e -> e.getValue() >= config.tierMinConfidence())
                .map(e -> new TierResult(e.getKey(), null))
                .orElseGet(() -> new TierResult(config.fallbackTier(), "low_tier_confidence"));
    }

    private record TierResult(ModelTier tier, String fallbackReason) {
    }
}
