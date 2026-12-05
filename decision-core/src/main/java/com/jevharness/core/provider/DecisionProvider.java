package com.jevharness.core.provider;

import com.jevharness.core.contract.DecisionRequest;
import com.jevharness.core.contract.RawTurnDecision;

/**
 * Evaluates a batched turn decision (tools, model tier, conditional instructions).
 */
@FunctionalInterface
public interface DecisionProvider {

    RawTurnDecision evaluate(DecisionRequest request);
}
