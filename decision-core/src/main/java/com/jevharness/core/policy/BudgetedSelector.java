package com.jevharness.core.policy;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.ToIntFunction;

/**
 * Shared deterministic selector for budgeted contracts (tools and conditional instructions)
 * so mandatory survival, fallback inclusion, sticky preference, and token budgets are
 * implemented once.
 */
final class BudgetedSelector {

    private BudgetedSelector() {
    }

    static <T> SelectionResult<T> select(
            List<T> items,
            Map<String, Double> scores,
            Set<String> stickyIds,
            double lowThreshold,
            int tokenBudget,
            Function<T, String> idFn,
            Function<T, Boolean> mandatoryFn,
            ToIntFunction<T> tokenCostFn
    ) {
        List<ScoredItem<T>> candidates = new ArrayList<>();
        Set<String> addedByFallback = new LinkedHashSet<>();

        for (T item : items) {
            String id = idFn.apply(item);
            boolean mandatory = mandatoryFn.apply(item);
            boolean sticky = stickyIds.contains(id);
            Double rawScore = scores.get(id);
            boolean invalidScore = rawScore == null || Double.isNaN(rawScore)
                    || rawScore < 0.0 || rawScore > 1.0;

            if (mandatory) {
                candidates.add(new ScoredItem<>(item, id, 1.0, true, false));
            } else if (invalidScore) {
                addedByFallback.add(id);
                candidates.add(new ScoredItem<>(item, id, lowThreshold, false, sticky));
            } else if (rawScore >= lowThreshold || sticky) {
                candidates.add(new ScoredItem<>(item, id, rawScore, false, sticky));
            }
        }

        if (tokenBudget <= 0) {
            List<T> all = candidates.stream().map(ScoredItem::item).toList();
            return new SelectionResult<>(all, addedByFallback, Set.of());
        }

        List<T> selected = new ArrayList<>();
        Set<String> droppedByBudget = new LinkedHashSet<>();
        int usedTokens = 0;

        for (ScoredItem<T> c : candidates) {
            if (c.mandatory()) {
                selected.add(c.item());
                usedTokens += tokenCostFn.applyAsInt(c.item());
            }
        }

        List<ScoredItem<T>> optional = candidates.stream()
                .filter(c -> !c.mandatory())
                .sorted(Comparator
                        .<ScoredItem<T>>comparingDouble(ScoredItem::score).reversed()
                        .thenComparing(ScoredItem::sticky, Comparator.reverseOrder()))
                .toList();

        for (ScoredItem<T> c : optional) {
            int cost = tokenCostFn.applyAsInt(c.item());
            if (usedTokens + cost <= tokenBudget) {
                selected.add(c.item());
                usedTokens += cost;
            } else {
                droppedByBudget.add(c.id());
            }
        }

        return new SelectionResult<>(selected, addedByFallback, droppedByBudget);
    }

    record SelectionResult<T>(
            List<T> selected,
            Set<String> addedByFallback,
            Set<String> droppedByBudget
    ) {
    }

    private record ScoredItem<T>(T item, String id, double score, boolean mandatory, boolean sticky) {
    }
}
