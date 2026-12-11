package com.jevharness.core.policy;

import com.jevharness.core.contract.ModelTier;

import java.util.Objects;

/**
 * Versioned thresholds, fallback tier, and cache behavior for {@link PolicyValidator}.
 */
public record PolicyConfig(
        String policyVersion,
        double lowThreshold,
        boolean monotonicCacheEnabled,
        ModelTier fallbackTier,
        double tierMinConfidence,
        double contextSummaryThreshold,
        double contextFullThreshold
) {
    public static final PolicyConfig DEFAULT =
            new PolicyConfig("v1", 0.25, true, ModelTier.BALANCED, 0.40, 0.25, 0.60);

    public PolicyConfig(
            String policyVersion,
            double lowThreshold,
            boolean monotonicCacheEnabled,
            ModelTier fallbackTier,
            double tierMinConfidence
    ) {
        this(policyVersion, lowThreshold, monotonicCacheEnabled, fallbackTier, tierMinConfidence, 0.25, 0.60);
    }

    public PolicyConfig {
        Objects.requireNonNull(policyVersion, "policyVersion must not be null");
        Objects.requireNonNull(fallbackTier, "fallbackTier must not be null");
        validateUnit("lowThreshold", lowThreshold);
        validateUnit("tierMinConfidence", tierMinConfidence);
        validateUnit("contextSummaryThreshold", contextSummaryThreshold);
        validateUnit("contextFullThreshold", contextFullThreshold);
    }

    private static void validateUnit(String name, double value) {
        if (Double.isNaN(value) || value < 0.0 || value > 1.0) {
            throw new IllegalArgumentException(name + " must be in [0.0, 1.0]");
        }
    }
}
