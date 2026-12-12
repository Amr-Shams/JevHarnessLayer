# JevHarnessLayer

A cache-aware, auditable decision layer beside **Spring AI 2.1** (`DecisionModel` + `ChatClient`).
Batches **Context Visibility (A)**, **Tool Disclosure (B)**, **Model Tier Routing (C)**, and **Conditional Instructions (D)** into one pre-turn decision call while preserving prompt prefix caching and enforcing defense-in-depth tool permissions.

## Modules

- `decision-core` — Pure Java 21 contracts, `PolicyValidator`, `BudgetedSelector`, `SessionToolState`, `DecisionTelemetry` (OpenTelemetry `DECISION` spans), and `JsonlLedgerStore`. Zero Spring dependencies.
- `decision-spring-ai` — Isolated `SpringAiJevDecisionAdapter` (`DecisionModel`), `DecisionRoutingAdvisor` (`CallAdvisor`), and `AuthorizedToolExecutionGuard` (`ToolCallingManager` wrapper).
- `decision-benchmark` — Internal Variant A/B/C benchmark runner, paired 95% CI statistics, and self-contained `report.html` generator.

## Use as a Maven Dependency (`0.1.0`)

Install locally (`mvn install`) or publish via GitHub + JitPack:

```xml
<dependency>
    <groupId>com.jevharness</groupId>
    <artifactId>decision-spring-ai</artifactId>
    <version>0.1.0</version>
</dependency>
```

For pure Java (without Spring AI):

```xml
<dependency>
    <groupId>com.jevharness</groupId>
    <artifactId>decision-core</artifactId>
    <version>0.1.0</version>
</dependency>
```

## Usage Examples

### 1. Wire `DecisionRoutingAdvisor` into Spring AI `ChatClient`

```java
// 1. Wrap Spring AI 2.1's DecisionModel (configure it with ObservationRegistry.NOOP to avoid double-cost spans)
DecisionProvider provider = new SpringAiJevDecisionAdapter(decisionModel, "jev-1.13.0");

DecisionRoutingAdvisor advisor = new DecisionRoutingAdvisor(
        provider,
        new PolicyValidator(),
        PolicyConfig.DEFAULT,
        new SessionToolState(),
        new DecisionTelemetry(openTelemetry.getTracer("my-agent")),
        new JsonlLedgerStore(Path.of("decisions.jsonl"))
);

// 2. Attach to ChatClient
ChatClient chatClient = ChatClient.builder(chatModel)
        .defaultAdvisors(advisor)
        .build();

// 3. Per-request call with user permissions & token budget in advisor context
String reply = chatClient.prompt()
        .user("Check order #1234")
        .options(ToolCallingChatOptions.builder()
                .toolCallbacks(ToolCallbacks.from(supportTools)))
        .advisors(a -> a
                .param(DecisionRoutingAdvisor.CTX_SESSION_ID, "session-42")
                .param(DecisionRoutingAdvisor.CTX_AUTHORIZED_TOOLS, Set.of("lookupOrder", "refundOrder"))
                .param(DecisionRoutingAdvisor.CTX_TOOL_BUDGET, 600))
        .call()
        .content();
```

### 2. Execution-Time Tool Permission Guard

Wrap Spring AI's `ToolCallingManager` so even a prompt-injected or hallucinated tool call is blocked before execution:

```java
AuthorizedToolExecutionGuard guard = new AuthorizedToolExecutionGuard(
        toolCallingManager,
        Set.of("lookupOrder", "refundOrder")
);
ToolExecutionResult result = guard.executeToolCalls(prompt, chatResponse);
```

### 3. Direct Batched Evaluation (Tools + Tier + Instructions + Context)

See [UsageExampleTest.java](decision-spring-ai/src/test/java/com/jevharness/spring/UsageExampleTest.java) for runnable zero-key examples of `@Tool` filtering, monotonic session caching, and `ContextItemSpec` (`FULL` / `SUMMARY` / `OMIT`).

## Quick Start & Tests (Zero API Keys Required)

All unit and integration tests run offline using `KeywordRuleDecisionProvider` and stubbed `DecisionModel` / `ModelTurnClient`:

```bash
mvn test
```

To run live benchmarks with Jev (`spring-ai-starter-model-systemone`) and DeepSeek, copy `.env.example` to `.env`:

```bash
cp .env.example .env
```

Fill in `SYSTEMONE_API_KEY` and `DEEPSEEK_API_KEY` (never commit `.env`).
