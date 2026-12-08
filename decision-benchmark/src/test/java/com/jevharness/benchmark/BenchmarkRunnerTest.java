package com.jevharness.benchmark;

import com.jevharness.benchmark.report.StaticReportGenerator;
import com.jevharness.benchmark.runner.BenchmarkRunner;
import com.jevharness.benchmark.runner.BenchmarkTask;
import com.jevharness.benchmark.runner.PairedStats;
import com.jevharness.benchmark.runner.TrialResult;
import com.jevharness.benchmark.variant.ModelTurnClient;
import com.jevharness.benchmark.variant.VariantType;
import com.jevharness.core.contract.ToolSpec;
import com.jevharness.core.policy.PolicyConfig;
import com.jevharness.core.provider.KeywordRuleDecisionProvider;
import com.jevharness.core.telemetry.DecisionTelemetry;
import io.opentelemetry.api.trace.TracerProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BenchmarkRunnerTest {

    @TempDir
    Path tempDir;

    @Test
    void runsAllThreeVariantsAndGeneratesStaticHtmlReport() throws Exception {
        ModelTurnClient stubClient = (variant, task, trial, tier, tools, instrs) -> {
            int schemaTokens = tools.stream().mapToInt(ToolSpec::estimatedSchemaTokens).sum();
            double cost = (schemaTokens + 100) * (variant == VariantType.C_JEV_HARNESS ? 0.000001 : 0.000003);
            int cached = variant == VariantType.A_ALL_TOOLS ? 0 : schemaTokens;
            int uncached = variant == VariantType.A_ALL_TOOLS ? schemaTokens + 100 : 100;
            return new ModelTurnClient.TurnExecutionOutcome(
                    true, cost, cached, uncached, 40, variant == VariantType.C_JEV_HARNESS ? 180L : 320L, 0, 0
            );
        };

        BenchmarkRunner runner = new BenchmarkRunner(
                new KeywordRuleDecisionProvider(),
                PolicyConfig.DEFAULT,
                new DecisionTelemetry(TracerProvider.noop().get("bench-test")),
                stubClient
        );

        List<ToolSpec> tools = List.of(
                new ToolSpec("lookup_order", "Lookup customer order status", 200, false),
                new ToolSpec("refund_payment", "Refund customer payment", 250, false),
                new ToolSpec("admin_wipe", "Wipe database", 300, false)
        );
        BenchmarkTask task = new BenchmarkTask(
                "task-order-1",
                "Please lookup_order for order 123",
                tools,
                Set.of("lookup_order", "refund_payment"),
                Set.of("lookup_order"),
                List.of(),
                400,
                0
        );

        List<TrialResult> results = runner.run(List.of(task), 2, tempDir);
        assertEquals(6, results.size());

        PairedStats.PairedDiff diff = PairedStats.compareCost(
                VariantType.B_TOOL_SEARCH, VariantType.C_JEV_HARNESS, results
        );
        assertTrue(diff.meanCostDiffUsd() < 0.0);

        Path reportHtml = tempDir.resolve("report.html");
        new StaticReportGenerator().generate(
                tempDir.resolve("runs.jsonl"),
                tempDir.resolve("decisions.jsonl"),
                reportHtml
        );

        assertTrue(Files.exists(reportHtml));
        String html = Files.readString(reportHtml);
        assertTrue(html.contains("JevHarness Benchmark"));
        assertTrue(html.contains("C_JEV_HARNESS"));
    }
}
