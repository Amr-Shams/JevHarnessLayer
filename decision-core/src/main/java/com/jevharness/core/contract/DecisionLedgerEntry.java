package com.jevharness.core.contract;

import java.time.Instant;
import java.util.Objects;

/**
 * Immutable audit record persisted to JSONL for offline policy replay.
 */
public record DecisionLedgerEntry(
        String decisionId,
        Instant timestamp,
        String policyVersion,
        DecisionRequest request,
        RawTurnDecision rawDecision,
        ValidatedTurnPlan validatedPlan
) {
    public DecisionLedgerEntry {
        Objects.requireNonNull(decisionId, "decisionId must not be null");
        Objects.requireNonNull(timestamp, "timestamp must not be null");
        Objects.requireNonNull(policyVersion, "policyVersion must not be null");
        Objects.requireNonNull(request, "request must not be null");
        Objects.requireNonNull(rawDecision, "rawDecision must not be null");
        Objects.requireNonNull(validatedPlan, "validatedPlan must not be null");
    }
}
