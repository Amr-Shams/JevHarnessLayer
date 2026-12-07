package com.jevharness.spring;

import com.jevharness.core.contract.DecisionLedgerEntry;
import com.jevharness.core.contract.DecisionRequest;
import com.jevharness.core.contract.InstructionSpec;
import com.jevharness.core.contract.RawTurnDecision;
import com.jevharness.core.contract.ToolSpec;
import com.jevharness.core.contract.ValidatedTurnPlan;
import com.jevharness.core.policy.PolicyConfig;
import com.jevharness.core.policy.PolicyValidator;
import com.jevharness.core.provider.DecisionProvider;
import com.jevharness.core.session.SessionToolState;
import com.jevharness.core.telemetry.DecisionTelemetry;
import com.jevharness.core.telemetry.JsonlLedgerStore;
import org.springframework.ai.chat.client.ChatClientRequest;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.client.advisor.api.CallAdvisor;
import org.springframework.ai.chat.client.advisor.api.CallAdvisorChain;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.ai.tool.ToolCallback;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Spring AI {@link CallAdvisor} and pre-call routing orchestrator.
 *
 * <p>Enforces permissions before calling {@link DecisionProvider}, applies
 * {@link PolicyValidator}, updates monotonic {@link SessionToolState}, filters
 * {@link ToolCallingChatOptions} before the LLM call, and records OTel + JSONL ledger entries.
 */
public final class DecisionRoutingAdvisor implements CallAdvisor {

    public static final String CTX_RUN_ID = "jev.runId";
    public static final String CTX_SESSION_ID = "jev.sessionId";
    public static final String CTX_TASK_ID = "jev.taskId";
    public static final String CTX_AUTHORIZED_TOOLS = "jev.authorizedTools";
    public static final String CTX_TOOL_BUDGET = "jev.toolTokenBudget";
    public static final String CTX_VALIDATED_PLAN = "jev.validatedPlan";

    private final DecisionProvider decisionProvider;
    private final PolicyValidator policyValidator;
    private final PolicyConfig policyConfig;
    private final SessionToolState sessionToolState;
    private final DecisionTelemetry telemetry;
    private final JsonlLedgerStore ledgerStore;

    public DecisionRoutingAdvisor(
            DecisionProvider decisionProvider,
            PolicyValidator policyValidator,
            PolicyConfig policyConfig,
            SessionToolState sessionToolState,
            DecisionTelemetry telemetry,
            JsonlLedgerStore ledgerStore
    ) {
        this.decisionProvider = decisionProvider;
        this.policyValidator = policyValidator;
        this.policyConfig = policyConfig;
        this.sessionToolState = sessionToolState;
        this.telemetry = telemetry;
        this.ledgerStore = ledgerStore;
    }

    @Override
    public String getName() {
        return "DecisionRoutingAdvisor";
    }

    @Override
    public int getOrder() {
        return 0;
    }

    @Override
    public ChatClientResponse adviseCall(ChatClientRequest chatClientRequest, CallAdvisorChain callAdvisorChain) {
        Prompt prompt = chatClientRequest.prompt();
        if (!(prompt.getOptions() instanceof ToolCallingChatOptions toolOptions)) {
            return callAdvisorChain.nextCall(chatClientRequest);
        }

        List<ToolCallback> callbacks = toolOptions.getToolCallbacks();
        if (callbacks == null || callbacks.isEmpty()) {
            return callAdvisorChain.nextCall(chatClientRequest);
        }

        var ctx = chatClientRequest.context();
        String runId = String.valueOf(ctx.getOrDefault(CTX_RUN_ID, "default-run"));
        String sessionId = String.valueOf(ctx.getOrDefault(CTX_SESSION_ID, "default-session"));
        String taskId = String.valueOf(ctx.getOrDefault(CTX_TASK_ID, "default-task"));
        int toolBudget = ctx.get(CTX_TOOL_BUDGET) instanceof Integer b ? b : 0;

        @SuppressWarnings("unchecked")
        Set<String> authorizedNames = ctx.get(CTX_AUTHORIZED_TOOLS) instanceof Set<?> s
                ? (Set<String>) s
                : callbacks.stream().map(cb -> cb.getToolDefinition().name()).collect(Collectors.toSet());

        List<ToolSpec> candidateSpecs = callbacks.stream()
                .map(cb -> new ToolSpec(
                        cb.getToolDefinition().name(),
                        cb.getToolDefinition().description(),
                        Math.max(50, cb.getToolDefinition().inputSchema().length() / 4),
                        false
                ))
                .toList();

        ValidatedTurnPlan plan = routeTurn(
                runId, sessionId, taskId, 0, prompt.getContents(),
                toolBudget, candidateSpecs, authorizedNames
        );

        Set<String> selectedNames = plan.toolPlan().selectedTools().stream()
                .map(ToolSpec::name)
                .collect(Collectors.toSet());

        List<ToolCallback> filteredCallbacks = callbacks.stream()
                .filter(cb -> selectedNames.contains(cb.getToolDefinition().name()))
                .toList();

        ToolCallingChatOptions updatedOptions = ToolCallingChatOptions.builder()
                .toolCallbacks(filteredCallbacks)
                .build();

        ChatClientRequest mutatedRequest = chatClientRequest.mutate()
                .prompt(prompt.mutate().chatOptions(updatedOptions).build())
                .context(CTX_VALIDATED_PLAN, plan)
                .build();

        return callAdvisorChain.nextCall(mutatedRequest);
    }

    public ValidatedTurnPlan routeTurn(
            String runId,
            String sessionId,
            String taskId,
            int turnIndex,
            String userPrompt,
            int toolTokenBudget,
            List<ToolSpec> candidateTools,
            Set<String> authorizedToolNames
    ) {
        return routeTurn(
                runId, sessionId, taskId, turnIndex, userPrompt,
                toolTokenBudget, candidateTools, authorizedToolNames,
                List.of(), 0
        );
    }

    public ValidatedTurnPlan routeTurn(
            String runId,
            String sessionId,
            String taskId,
            int turnIndex,
            String userPrompt,
            int toolTokenBudget,
            List<ToolSpec> candidateTools,
            Set<String> authorizedToolNames,
            List<InstructionSpec> availableInstructions,
            int instructionTokenBudget
    ) {
        List<ToolSpec> authorized = candidateTools.stream()
                .filter(t -> authorizedToolNames.contains(t.name()))
                .toList();

        Set<String> active = sessionToolState.getActiveTools(sessionId);
        DecisionRequest request = new DecisionRequest(
                runId, sessionId, taskId, turnIndex, userPrompt, active,
                toolTokenBudget, authorized, availableInstructions, instructionTokenBudget
        );

        RawTurnDecision raw = decisionProvider.evaluate(request);
        ValidatedTurnPlan plan = policyValidator.validate(request, raw, policyConfig);

        if (policyConfig.monotonicCacheEnabled()) {
            Set<String> selectedNames = plan.toolPlan().selectedTools().stream()
                    .map(ToolSpec::name)
                    .collect(Collectors.toSet());
            sessionToolState.recordSelected(sessionId, selectedNames);
        }

        DecisionLedgerEntry entry = new DecisionLedgerEntry(
                UUID.randomUUID().toString(),
                Instant.now(),
                policyConfig.policyVersion(),
                request,
                raw,
                plan
        );
        telemetry.recordTurnDecision(entry);
        ledgerStore.append(entry);

        return plan;
    }
}
