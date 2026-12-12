# JevHarnessLayer

A cache-aware, auditable decision layer beside **Spring AI 2.1** (`DecisionModel` + `ChatClient`).
Batches **Context Visibility (A)**, **Tool Disclosure (B)**, **Model Tier Routing (C)**, and **Conditional Instructions (D)** into one pre-turn decision call while preserving prompt prefix caching and enforcing defense-in-depth tool permissions.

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
