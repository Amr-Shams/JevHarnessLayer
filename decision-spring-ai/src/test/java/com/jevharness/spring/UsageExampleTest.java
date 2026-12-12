package com.jevharness.spring;

import com.jevharness.core.contract.ContextItemSpec;
import com.jevharness.core.contract.InstructionSpec;
import com.jevharness.core.contract.ModelTier;
import com.jevharness.core.contract.ToolSpec;
import com.jevharness.core.contract.ValidatedTurnPlan;
import com.jevharness.core.policy.PolicyConfig;
import com.jevharness.core.policy.PolicyValidator;
import com.jevharness.core.provider.KeywordRuleDecisionProvider;
import com.jevharness.core.session.SessionToolState;
import com.jevharness.core.telemetry.DecisionTelemetry;
import com.jevharness.core.telemetry.JsonlLedgerStore;
import io.opentelemetry.api.trace.TracerProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.ai.support.ToolCallbacks;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.annotation.Tool;

import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Runnable examples demonstrating tool calling, RBAC filtering, and batched
 * context/instruction/model routing without requiring live API keys.
 */
class UsageExampleTest {

    @TempDir
    Path tempDir;

    static class SupportTools {
        @Tool(description = "Look up customer order status by order ID")
        public String lookupOrder(String orderId) {
            return "Order " + orderId + " is SHIPPED";
        }

        @Tool(description = "Issue a full refund for an order")
        public String refundOrder(String orderId) {
            return "Refunded " + orderId;
        }

        @Tool(description = "Delete a customer account permanently")
        public String deleteAccount(String userId) {
            return "Deleted " + userId;
        }
    }

    @Test
    void toolCallingWithPermissionsAndExecutionGuard() {
        // 1. Convert Spring AI @Tool methods to ToolCallbacks -> ToolSpecs
        ToolCallback[] callbacks = ToolCallbacks.from(new SupportTools());
        List<ToolSpec> candidateSpecs = Arrays.stream(callbacks)
                .map(cb -> new ToolSpec(
                        cb.getToolDefinition().name(),
                        cb.getToolDefinition().description(),
                        120,
                        false
                ))
                .toList();

        // 2. Wire the advisor (swap KeywordRuleDecisionProvider for SpringAiJevDecisionAdapter in prod)
        DecisionRoutingAdvisor advisor = new DecisionRoutingAdvisor(
                new KeywordRuleDecisionProvider(),
                new PolicyValidator(),
                PolicyConfig.DEFAULT,
                new SessionToolState(),
                new DecisionTelemetry(TracerProvider.noop().get("example")),
                new JsonlLedgerStore(tempDir.resolve("decisions.jsonl"))
        );

        // 3. User is only authorized for lookupOrder & refundOrder (NOT deleteAccount)
        Set<String> userPermissions = Set.of("lookupOrder", "refundOrder");

        ValidatedTurnPlan plan = advisor.routeTurn(
                "run-demo",
                "session-42",
                "task-order-status",
                0,
                "Can you lookupOrder for #1234?",
                400,
                candidateSpecs,
                userPermissions,
                List.of(new InstructionSpec("tone_polite", "Be concise and polite", 40, true)),
                200
        );

        List<String> selectedToolNames = plan.toolPlan().selectedTools().stream()
                .map(ToolSpec::name)
                .toList();

        assertTrue(selectedToolNames.contains("lookupOrder"));
        assertFalse(selectedToolNames.contains("deleteAccount"));
        assertEquals(ModelTier.FAST, plan.selectedTier());

        // 4. Execution-time guard blocks any hallucinated unauthorized tool call
        AuthorizedToolExecutionGuard guard = new AuthorizedToolExecutionGuard();
        guard.assertAuthorized("lookupOrder", userPermissions);
        assertThrows(SecurityException.class, () ->
                guard.assertAuthorized("deleteAccount", userPermissions));
    }

    @Test
    void batchedTurnWithContextVisibility() {
        PolicyValidator validator = new PolicyValidator();
        KeywordRuleDecisionProvider provider = new KeywordRuleDecisionProvider();

        var request = new com.jevharness.core.contract.DecisionRequest(
                "run-demo",
                "session-42",
                "task-refund-policy",
                1,
                "What is the refund_policy for damaged items?",
                Set.of("lookupOrder"),
                500,
                List.of(new ToolSpec("lookupOrder", "Look up order", 100, false)),
                List.of(new InstructionSpec("core_policy", "Follow company policy", 50, true)),
                100,
                List.of(
                        new ContextItemSpec("refund_policy", ContextItemSpec.Kind.DOCUMENT, "Damaged item refund rules", 300, 80, false),
                        new ContextItemSpec("old_chat", ContextItemSpec.Kind.HISTORY, "Unrelated greeting", 200, 40, false)
                ),
                350
        );

        var raw = provider.evaluate(request);
        ValidatedTurnPlan plan = validator.validate(request, raw, PolicyConfig.DEFAULT);

        // Monotonic session cache keeps lookupOrder active; context keeps refund_policy
        assertEquals(1, plan.toolPlan().selectedTools().size());
        assertFalse(plan.selectedContext().isEmpty());
    }
}
