package com.jevharness.core.telemetry;

import com.jevharness.core.contract.DecisionLedgerEntry;
import com.jevharness.core.contract.ProviderMeta;
import com.jevharness.core.contract.ValidatedToolPlan;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.StatusCode;
import io.opentelemetry.api.trace.Tracer;

/**
 * Emits OpenTelemetry {@code decision.turn} spans using only
 * redacted IDs, counts, and model metadata (never raw prompts or tool arguments).
 */
public final class DecisionTelemetry {

    private final Tracer tracer;

    public DecisionTelemetry(Tracer tracer) {
        this.tracer = tracer;
    }

    public void recordTurnDecision(DecisionLedgerEntry entry) {
        Span span = tracer.spanBuilder("decision.tool_selection").startSpan();
        try {
            var req = entry.request();
            ProviderMeta meta = entry.rawDecision().meta();
            var turnPlan = entry.validatedPlan();
            ValidatedToolPlan toolPlan = turnPlan.toolPlan();

            span.setAttribute("openinference.span.kind", "DECISION");
            span.setAttribute("decision.id", entry.decisionId());
            span.setAttribute("decision.run_id", req.runId());
            span.setAttribute("decision.session_id", req.sessionId());
            span.setAttribute("decision.task_id", req.taskId());
            span.setAttribute("decision.policy_version", entry.policyVersion());
            span.setAttribute("decision.model_name", meta.modelName());
            span.setAttribute("decision.status", meta.status().name());
            span.setAttribute("decision.latency_ms", meta.latencyMs());
            span.setAttribute("decision.token_count.input", meta.inputTokens());
            span.setAttribute("decision.token_count.output", meta.outputTokens());
            span.setAttribute("decision.tools.authorized_count", req.authorizedTools().size());
            span.setAttribute("decision.tools.selected_count", toolPlan.selectedTools().size());
            span.setAttribute("decision.tools.dropped_by_budget_count", toolPlan.droppedByBudget().size());
            span.setAttribute("decision.tier.selected", turnPlan.selectedTier().name());
            span.setAttribute("decision.instructions.selected_count", turnPlan.selectedInstructions().size());
            span.setAttribute("decision.context.selected_count", turnPlan.selectedContext().size());

            if (toolPlan.fallbackReason() != null) {
                span.setAttribute("decision.fallback_reason", toolPlan.fallbackReason());
                span.setStatus(StatusCode.OK, "fallback_applied");
            } else {
                span.setStatus(StatusCode.OK);
            }
        } finally {
            span.end();
        }
    }
}
