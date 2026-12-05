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
        double tierMinConfidence
) {
    public static final PolicyConfig DEFAULT =
            new PolicyConfig("v1", 0.25, true, ModelTier.BALANCED, 0.40);

    public PolicyConfig {
        Objects.requireNonNull(policyVersion, "policyVersion must not be null");
        Objects.requireNonNull(fallbackTier, "fallbackTier must not be null");
        if (Double.isNaN(lowThreshold) || lowThreshold < 0.0 || lowThreshold > 1.0) {
            throw new IllegalArgumentException("lowThreshold must be in [0.0, 1.0]");
        }
        if (Double.isNaN(tierMinConfidence) || tierMinConfidence < 0.0 || tierMinConfidence > 1.0) {
            throw new IllegalArgumentException("tierMinConfidence must be in [0.0, 1.0]");
        }
    }
}
