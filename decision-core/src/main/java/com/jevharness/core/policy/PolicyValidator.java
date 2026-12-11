package com.jevharness.core.policy;

import com.jevharness.core.contract.ContextItemSpec;
import com.jevharness.core.contract.DecisionRequest;
import com.jevharness.core.contract.InstructionSpec;
import com.jevharness.core.contract.ModelTier;
import com.jevharness.core.contract.ProviderMeta;
import com.jevharness.core.contract.RawTurnDecision;
import com.jevharness.core.contract.SelectedContextItem;
import com.jevharness.core.contract.ToolSpec;
import com.jevharness.core.contract.ValidatedToolPlan;
import com.jevharness.core.contract.ValidatedTurnPlan;
import com.jevharness.core.contract.VisibilityLevel;

import java.util.ArrayList;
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
            List<SelectedContextItem> allFullContext = request.contextItems().stream()
                    .map(c -> new SelectedContextItem(c, VisibilityLevel.FULL, c.fullTokens()))
                    .toList();
            return new ValidatedTurnPlan(
                    toolPlan,
                    config.fallbackTier(),
                    reason,
                    request.availableInstructions(),
                    Set.of(),
                    reason,
                    allFullContext,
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

        ContextResult contextResult = selectContext(
                request.contextItems(), raw.contextScores(), request.contextTokenBudget(), config
        );

        return new ValidatedTurnPlan(
                toolPlan,
                tierResult.tier(),
                tierResult.fallbackReason(),
                instrSelection.selected(),
                instrSelection.droppedByBudget(),
                null,
                contextResult.selected(),
                contextResult.omittedByBudget(),
                null
        );
    }

    private ContextResult selectContext(
            List<ContextItemSpec> items,
            Map<String, Double> scores,
            int budget,
            PolicyConfig config
    ) {
        if (items.isEmpty()) {
            return new ContextResult(List.of(), Set.of());
        }

        List<ScoredContext> candidates = new ArrayList<>();
        for (ContextItemSpec item : items) {
            Double raw = scores.get(item.id());
            boolean invalid = raw == null || Double.isNaN(raw) || raw < 0.0 || raw > 1.0;
            double effectiveScore = item.mandatory() ? 1.0 : (invalid ? config.contextSummaryThreshold() : raw);

            VisibilityLevel desired;
            if (item.mandatory() || effectiveScore >= config.contextFullThreshold()) {
                desired = VisibilityLevel.FULL;
            } else if (effectiveScore >= config.contextSummaryThreshold()) {
                desired = VisibilityLevel.SUMMARY;
            } else {
                desired = VisibilityLevel.OMIT;
            }

            if (desired != VisibilityLevel.OMIT) {
                candidates.add(new ScoredContext(item, effectiveScore, desired));
            }
        }

        List<SelectedContextItem> selected = new ArrayList<>();
        Set<String> omittedByBudget = new LinkedHashSet<>();
        int used = 0;

        for (ScoredContext c : candidates) {
            if (c.item().mandatory()) {
                selected.add(new SelectedContextItem(c.item(), VisibilityLevel.FULL, c.item().fullTokens()));
                used += c.item().fullTokens();
            }
        }

        List<ScoredContext> optional = candidates.stream()
                .filter(c -> !c.item().mandatory())
                .sorted(Comparator.comparingDouble(ScoredContext::score).reversed())
                .toList();

        for (ScoredContext c : optional) {
            int fullCost = c.item().fullTokens();
            int sumCost = c.item().summaryTokens();
            if (budget <= 0) {
                int cost = c.desired() == VisibilityLevel.FULL ? fullCost : sumCost;
                selected.add(new SelectedContextItem(c.item(), c.desired(), cost));
            } else if (c.desired() == VisibilityLevel.FULL && used + fullCost <= budget) {
                selected.add(new SelectedContextItem(c.item(), VisibilityLevel.FULL, fullCost));
                used += fullCost;
            } else if (used + sumCost <= budget) {
                selected.add(new SelectedContextItem(c.item(), VisibilityLevel.SUMMARY, sumCost));
                used += sumCost;
            } else {
                omittedByBudget.add(c.item().id());
            }
        }

        return new ContextResult(selected, omittedByBudget);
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

    private record ScoredContext(ContextItemSpec item, double score, VisibilityLevel desired) {
    }

    private record ContextResult(List<SelectedContextItem> selected, Set<String> omittedByBudget) {
    }

    private record TierResult(ModelTier tier, String fallbackReason) {
    }
}
