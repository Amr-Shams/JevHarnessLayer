package com.jevharness.core;

import com.jevharness.core.contract.DecisionRequest;
import com.jevharness.core.contract.InstructionSpec;
import com.jevharness.core.contract.ModelTier;
import com.jevharness.core.contract.ProviderMeta;
import com.jevharness.core.contract.RawTurnDecision;
import com.jevharness.core.contract.ToolSpec;
import com.jevharness.core.contract.ValidatedTurnPlan;
import com.jevharness.core.policy.PolicyConfig;
import com.jevharness.core.policy.PolicyValidator;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PolicyValidatorTest {

    private final PolicyValidator validator = new PolicyValidator();

    @Test
    void providerTimeoutFallsBackToAllAuthorizedToolsAndFallbackTier() {
        List<ToolSpec> authorized = List.of(
                new ToolSpec("search_docs", "Search documentation", 100, false),
                new ToolSpec("get_ticket", "Fetch support ticket", 100, false)
        );
        DecisionRequest request = new DecisionRequest(
                "run-1", "sess-1", "task-1", 0, "help", Set.of(), 50, authorized
        );
        RawTurnDecision timeout = RawTurnDecision.failure(
                ProviderMeta.Status.TIMEOUT, "jev-1.13.0", 2000L, "deadline exceeded"
        );

        ValidatedTurnPlan plan = validator.validate(request, timeout, PolicyConfig.DEFAULT);

        assertEquals(2, plan.toolPlan().selectedTools().size());
        assertNotNull(plan.toolPlan().fallbackReason());
        assertTrue(plan.toolPlan().fallbackReason().contains("TIMEOUT"));
        assertEquals(ModelTier.BALANCED, plan.selectedTier());
    }

    @Test
    void mandatoryToolsAndInstructionsSurviveZeroScoreAndExceededBudget() {
        ToolSpec mandatoryTool = new ToolSpec("escalate", "Escalate to human", 500, true);
        ToolSpec optionalHighTool = new ToolSpec("lookup_order", "Lookup order", 100, false);
        InstructionSpec mandatoryInstr = new InstructionSpec("safety_rules", "Core policy", 400, true);
        InstructionSpec optionalInstr = new InstructionSpec("refund_guide", "Refund steps", 100, false);

        DecisionRequest request = new DecisionRequest(
                "run-1", "sess-1", "task-2", 0, "order status", Set.of(),
                150, List.of(mandatoryTool, optionalHighTool),
                List.of(mandatoryInstr, optionalInstr), 150
        );
        RawTurnDecision raw = new RawTurnDecision(
                ProviderMeta.ok("keyword-rule-v1", 1L, 0, 0),
                Map.of("escalate", 0.0, "lookup_order", 0.95),
                Map.of(ModelTier.FAST, 0.9, ModelTier.BALANCED, 0.3),
                Map.of("safety_rules", 0.0, "refund_guide", 0.9)
        );

        ValidatedTurnPlan plan = validator.validate(request, raw, PolicyConfig.DEFAULT);

        assertEquals(List.of("escalate"), plan.toolPlan().selectedTools().stream().map(ToolSpec::name).toList());
        assertTrue(plan.toolPlan().droppedByBudget().contains("lookup_order"));
        assertEquals(ModelTier.FAST, plan.selectedTier());
        assertEquals(List.of("safety_rules"), plan.selectedInstructions().stream().map(InstructionSpec::id).toList());
        assertTrue(plan.droppedInstructionsByBudget().contains("refund_guide"));
    }
}
