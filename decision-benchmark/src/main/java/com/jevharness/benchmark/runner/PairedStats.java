package com.jevharness.benchmark.runner;

import com.jevharness.benchmark.variant.VariantType;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Computes summary metrics (success rate, cost per success, P50/P95 latency,
 * cached vs. uncached token ratios) and paired-difference 95% confidence intervals.
 */
public final class PairedStats {

    private PairedStats() {
    }

    public static VariantSummary summarize(VariantType variant, List<TrialResult> trials) {
        List<TrialResult> filtered = trials.stream()
                .filter(t -> t.variant() == variant)
                .toList();
        if (filtered.isEmpty()) {
            return new VariantSummary(variant, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0);
        }

        int count = filtered.size();
        long successes = filtered.stream().filter(TrialResult::success).count();
        double successRate = (double) successes / count;
        double totalCost = filtered.stream().mapToDouble(TrialResult::costUsd).sum();
        double costPerSuccess = successes == 0 ? Double.POSITIVE_INFINITY : totalCost / successes;

        long totalCached = filtered.stream().mapToLong(TrialResult::cachedInputTokens).sum();
        long totalUncached = filtered.stream().mapToLong(TrialResult::uncachedInputTokens).sum();
        double cacheHitRate = (totalCached + totalUncached) == 0
                ? 0.0
                : (double) totalCached / (totalCached + totalUncached);

        List<Long> latencies = filtered.stream()
                .map(TrialResult::latencyMs)
                .sorted()
                .toList();
        long p50 = percentile(latencies, 0.50);
        long p95 = percentile(latencies, 0.95);

        int missedTools = filtered.stream().mapToInt(TrialResult::missedTools).sum();
        int permissionViolations = filtered.stream().mapToInt(TrialResult::permissionViolations).sum();

        return new VariantSummary(
                variant, count, successRate, costPerSuccess,
                totalCached, totalUncached, cacheHitRate, p50, p95,
                missedTools, permissionViolations
        );
    }

    /**
     * Computes paired cost differences (treatment - baseline) matched by {@code taskId:trialIndex}.
     */
    public static PairedDiff compareCost(
            VariantType baseline,
            VariantType treatment,
            List<TrialResult> trials
    ) {
        Map<String, TrialResult> baseMap = trials.stream()
                .filter(t -> t.variant() == baseline)
                .collect(Collectors.toMap(t -> t.taskId() + ":" + t.trialIndex(), t -> t, (a, b) -> a));

        List<Double> diffs = new ArrayList<>();
        for (TrialResult t : trials) {
            if (t.variant() != treatment) {
                continue;
            }
            TrialResult b = baseMap.get(t.taskId() + ":" + t.trialIndex());
            if (b != null) {
                diffs.add(t.costUsd() - b.costUsd());
            }
        }

        if (diffs.isEmpty()) {
            return new PairedDiff(baseline, treatment, 0, 0.0, 0.0);
        }

        double mean = diffs.stream().mapToDouble(Double::doubleValue).average().orElse(0.0);
        if (diffs.size() == 1) {
            return new PairedDiff(baseline, treatment, 1, mean, 0.0);
        }

        double variance = diffs.stream()
                .mapToDouble(d -> (d - mean) * (d - mean))
                .sum() / (diffs.size() - 1);
        double stdErr = Math.sqrt(variance / diffs.size());
        double ci95 = 1.96 * stdErr;
        return new PairedDiff(baseline, treatment, diffs.size(), mean, ci95);
    }

    private static long percentile(List<Long> sorted, double p) {
        if (sorted.isEmpty()) {
            return 0L;
        }
        int idx = (int) Math.ceil(p * sorted.size()) - 1;
        return sorted.get(Math.max(0, Math.min(idx, sorted.size() - 1)));
    }

    public record VariantSummary(
            VariantType variant,
            int trialCount,
            double successRate,
            double costPerSuccessUsd,
            long totalCachedInputTokens,
            long totalUncachedInputTokens,
            double cacheHitRate,
            long p50LatencyMs,
            long p95LatencyMs,
            int totalMissedTools,
            int totalPermissionViolations
    ) {
    }

    public record PairedDiff(
            VariantType baseline,
            VariantType treatment,
            int pairs,
            double meanCostDiffUsd,
            double ci95HalfWidthUsd
    ) {
    }
}
