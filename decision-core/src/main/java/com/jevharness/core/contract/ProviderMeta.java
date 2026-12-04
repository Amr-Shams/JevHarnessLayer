package com.jevharness.core.contract;

import java.util.Objects;

/**
 * Shared provider transport/usage metadata for a single batched decision call.
 */
public record ProviderMeta(
        Status status,
        String modelName,
        long latencyMs,
        int inputTokens,
        int outputTokens,
        String errorReason
) {
    public enum Status {
        OK,
        TIMEOUT,
        ERROR,
        REFUSAL
    }

    public ProviderMeta {
        Objects.requireNonNull(status, "status must not be null");
        modelName = modelName == null ? "unknown" : modelName;
    }

    public static ProviderMeta ok(String modelName, long latencyMs, int inputTokens, int outputTokens) {
        return new ProviderMeta(Status.OK, modelName, latencyMs, inputTokens, outputTokens, null);
    }

    public static ProviderMeta failure(Status status, String modelName, long latencyMs, String reason) {
        if (status == Status.OK) {
            throw new IllegalArgumentException("Failure status cannot be OK");
        }
        return new ProviderMeta(status, modelName, latencyMs, 0, 0, reason);
    }
}
