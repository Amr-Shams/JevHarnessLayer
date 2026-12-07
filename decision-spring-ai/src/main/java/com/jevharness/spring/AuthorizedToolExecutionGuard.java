package com.jevharness.spring;

import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.ToolCallingManager;
import org.springframework.ai.model.tool.ToolExecutionResult;

import java.util.Objects;
import java.util.Set;

/**
 * Execution-time permission guard wrapping Spring AI's {@link ToolCallingManager}.
 * Re-checks user permissions right before any tool is executed, even if the model
 * hallucinates an unauthorized tool name.
 */
public final class AuthorizedToolExecutionGuard {

    private final ToolCallingManager delegate;
    private final Set<String> authorizedToolNames;

    public AuthorizedToolExecutionGuard() {
        this(null, Set.of());
    }

    public AuthorizedToolExecutionGuard(ToolCallingManager delegate, Set<String> authorizedToolNames) {
        this.delegate = delegate;
        this.authorizedToolNames = authorizedToolNames == null ? Set.of() : Set.copyOf(authorizedToolNames);
    }

    public ToolExecutionResult executeToolCalls(Prompt prompt, ChatResponse chatResponse) {
        Objects.requireNonNull(delegate, "ToolCallingManager delegate must be configured");
        if (chatResponse != null && chatResponse.getResults() != null) {
            for (Generation gen : chatResponse.getResults()) {
                AssistantMessage msg = gen.getOutput();
                if (msg != null && msg.hasToolCalls()) {
                    for (AssistantMessage.ToolCall call : msg.getToolCalls()) {
                        assertAuthorized(call.name(), authorizedToolNames);
                    }
                }
            }
        }
        return delegate.executeToolCalls(prompt, chatResponse);
    }

    public void assertAuthorized(String toolName, Set<String> authorizedTools) {
        if (!authorizedTools.contains(toolName)) {
            throw new SecurityException("Unauthorized tool execution blocked: " + toolName);
        }
    }
}
