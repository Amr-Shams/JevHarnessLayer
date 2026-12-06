package com.jevharness.core;

import com.jevharness.core.contract.DecisionLedgerEntry;
import com.jevharness.core.contract.DecisionRequest;
import com.jevharness.core.contract.ModelTier;
import com.jevharness.core.contract.ProviderMeta;
import com.jevharness.core.contract.RawTurnDecision;
import com.jevharness.core.contract.ToolSpec;
import com.jevharness.core.contract.ValidatedToolPlan;
import com.jevharness.core.contract.ValidatedTurnPlan;
import com.jevharness.core.telemetry.DecisionTelemetry;
import io.opentelemetry.api.common.AttributeKey;
import io.opentelemetry.sdk.OpenTelemetrySdk;
import io.opentelemetry.sdk.testing.exporter.InMemorySpanExporter;
import io.opentelemetry.sdk.trace.SdkTracerProvider;
import io.opentelemetry.sdk.trace.data.SpanData;
import io.opentelemetry.sdk.trace.export.SimpleSpanProcessor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

class DecisionTelemetryTest {

    private InMemorySpanExporter spanExporter;
    private SdkTracerProvider tracerProvider;
    private DecisionTelemetry telemetry;

    @BeforeEach
    void setUp() {
        spanExporter = InMemorySpanExporter.create();
        tracerProvider = SdkTracerProvider.builder()
                .addSpanProcessor(SimpleSpanProcessor.create(spanExporter))
                .build();
        OpenTelemetrySdk otel = OpenTelemetrySdk.builder()
                .setTracerProvider(tracerProvider)
                .build();
        telemetry = new DecisionTelemetry(otel.getTracer("jev-harness-test"));
    }

    @AfterEach
    void tearDown() {
        tracerProvider.close();
    }

    @Test
    void emitsDecisionSpanWithRedactedAttributesAndNoPrompts() {
        ToolSpec tool = new ToolSpec("search_docs", "Search docs", 120, false);
        DecisionRequest request = new DecisionRequest(
                "run-42", "sess-7", "task-3", 1, "secret user prompt", Set.of(), 500, List.of(tool)
        );
        RawTurnDecision raw = new RawTurnDecision(
                ProviderMeta.ok("jev-1.13.0", 12L, 85, 4),
                Map.of("search_docs", 0.9),
                Map.of(ModelTier.FAST, 0.85),
                Map.of()
        );
        ValidatedToolPlan toolPlan = new ValidatedToolPlan(List.of(tool), Set.of(), Set.of(), null);
        ValidatedTurnPlan turnPlan = new ValidatedTurnPlan(
                toolPlan, ModelTier.FAST, null, List.of(), Set.of(), null
        );
        DecisionLedgerEntry entry = new DecisionLedgerEntry(
                "dec-1", Instant.now(), "v1", request, raw, turnPlan
        );

        telemetry.recordTurnDecision(entry);

        List<SpanData> spans = spanExporter.getFinishedSpanItems();
        assertEquals(1, spans.size());
        SpanData span = spans.getFirst();
        assertEquals("decision.tool_selection", span.getName());
        assertEquals("DECISION", span.getAttributes().get(AttributeKey.stringKey("openinference.span.kind")));
        assertEquals("jev-1.13.0", span.getAttributes().get(AttributeKey.stringKey("decision.model_name")));
        assertEquals("FAST", span.getAttributes().get(AttributeKey.stringKey("decision.tier.selected")));
        assertEquals(85L, span.getAttributes().get(AttributeKey.longKey("decision.token_count.input")));
        assertEquals(4L, span.getAttributes().get(AttributeKey.longKey("decision.token_count.output")));
        assertEquals(1L, span.getAttributes().get(AttributeKey.longKey("decision.tools.selected_count")));
    }
}
