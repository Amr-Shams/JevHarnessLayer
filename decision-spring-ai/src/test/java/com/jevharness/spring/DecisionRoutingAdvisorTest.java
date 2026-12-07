package com.jevharness.spring;

import com.jevharness.core.contract.DecisionRequest;
import com.jevharness.core.contract.ModelTier;
import com.jevharness.core.contract.ProviderMeta;
import com.jevharness.core.contract.RawTurnDecision;
import com.jevharness.core.contract.ToolSpec;
import com.jevharness.core.contract.ValidatedTurnPlan;
import com.jevharness.core.policy.PolicyConfig;
import com.jevharness.core.policy.PolicyValidator;
import com.jevharness.core.provider.DecisionProvider;
import com.jevharness.core.session.SessionToolState;
import com.jevharness.core.telemetry.DecisionTelemetry;
import com.jevharness.core.telemetry.JsonlLedgerStore;
import io.opentelemetry.api.trace.TracerProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.ai.decision.DecisionModel;
import org.springframework.ai.decision.DecisionResponse;
import org.springframework.ai.decision.answer.ChoiceAnswer;
import org.springframework.ai.decision.answer.YesNoAnswer;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DecisionRoutingAdvisorTest {

    @TempDir
    Path tempDir;

    @Test
    void unauthorizedToolNeverReachesDecisionProviderOrSelectedPlan() {
        List<String> seenByProvider = new ArrayList<>();
        DecisionProvider spyProvider = request -> {
            request.authorizedTools().forEach(t -> seenByProvider.add(t.name()));
            return new RawTurnDecision(
                    ProviderMeta.ok("spy-provider", 1L, 0, 0),
                    Map.of("search_docs", 0.9, "delete_account", 1.0),
                    Map.of(ModelTier.FAST, 0.9),
                    Map.of()
            );
        };

        DecisionRoutingAdvisor advisor = new DecisionRoutingAdvisor(
                spyProvider,
                new PolicyValidator(),
                PolicyConfig.DEFAULT,
                new SessionToolState(),
                new DecisionTelemetry(TracerProvider.noop().get("test")),
                new JsonlLedgerStore(tempDir.resolve("decisions.jsonl"))
        );

        List<ToolSpec> allTools = List.of(
                new ToolSpec("search_docs", "Search docs", 100, false),
                new ToolSpec("delete_account", "Delete user account", 100, true)
        );

        ValidatedTurnPlan plan = advisor.routeTurn(
                "run-1", "sess-1", "task-1", 0, "delete my account", 500,
                allTools, Set.of("search_docs")
        );

        assertFalse(seenByProvider.contains("delete_account"));
        assertEquals(List.of("search_docs"),
                plan.toolPlan().selectedTools().stream().map(ToolSpec::name).toList());
    }

    @Test
    void executionGuardBlocksUnauthorizedToolCall() {
        AuthorizedToolExecutionGuard guard = new AuthorizedToolExecutionGuard();
        assertThrows(SecurityException.class, () ->
                guard.assertAuthorized("delete_account", Set.of("search_docs")));
    }
}
