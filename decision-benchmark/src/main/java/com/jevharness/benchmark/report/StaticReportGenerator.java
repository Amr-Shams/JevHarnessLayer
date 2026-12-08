package com.jevharness.benchmark.report;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jevharness.benchmark.runner.PairedStats;
import com.jevharness.benchmark.runner.TrialResult;
import com.jevharness.benchmark.variant.VariantType;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

/**
 * Generates a self-contained {@code report.html} viewer from {@code runs.jsonl}
 * and {@code decisions.jsonl} with zero backend server required.
 */
public final class StaticReportGenerator {

    private final ObjectMapper mapper = new ObjectMapper().findAndRegisterModules();

    public void generate(Path runsFile, Path decisionsFile, Path outputHtml) {
        try {
            List<TrialResult> trials = readRuns(runsFile);
            List<String> decisionLines = Files.exists(decisionsFile)
                    ? Files.readAllLines(decisionsFile).stream().filter(l -> !l.isBlank()).toList()
                    : List.of();

            PairedStats.VariantSummary sumA = PairedStats.summarize(VariantType.A_ALL_TOOLS, trials);
            PairedStats.VariantSummary sumB = PairedStats.summarize(VariantType.B_TOOL_SEARCH, trials);
            PairedStats.VariantSummary sumC = PairedStats.summarize(VariantType.C_JEV_HARNESS, trials);
            PairedStats.PairedDiff cVsB = PairedStats.compareCost(
                    VariantType.B_TOOL_SEARCH, VariantType.C_JEV_HARNESS, trials
            );

            String html = buildHtml(sumA, sumB, sumC, cVsB, trials, decisionLines);
            if (outputHtml.getParent() != null) {
                Files.createDirectories(outputHtml.getParent());
            }
            Files.writeString(outputHtml, html);
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to generate static HTML report", e);
        }
    }

    private List<TrialResult> readRuns(Path runsFile) throws IOException {
        if (!Files.exists(runsFile)) {
            return List.of();
        }
        return Files.readAllLines(runsFile).stream()
                .filter(l -> !l.isBlank())
                .map(line -> {
                    try {
                        return mapper.readValue(line, TrialResult.class);
                    } catch (IOException e) {
                        throw new UncheckedIOException(e);
                    }
                })
                .toList();
    }

    private String buildHtml(
            PairedStats.VariantSummary sumA,
            PairedStats.VariantSummary sumB,
            PairedStats.VariantSummary sumC,
            PairedStats.PairedDiff cVsB,
            List<TrialResult> trials,
            List<String> decisionLines
    ) throws IOException {
        String runsJson = mapper.writeValueAsString(trials);
        String decisionsJson = "[" + String.join(",", decisionLines) + "]";

        return """
                <!DOCTYPE html>
                <html lang="en">
                <head>
                  <meta charset="UTF-8" />
                  <meta name="viewport" content="width=device-width, initial-scale=1.0" />
                  <title>JevHarness Benchmark &amp; Decision Ledger</title>
                  <style>
                    :root { --bg:#0f172a; --card:#1e293b; --border:#334155; --text:#e2e8f0; --muted:#94a3b8; --accent:#38bdf8; --ok:#34d399; --warn:#fbbf24; }
                    body { font-family: system-ui, -apple-system, sans-serif; background: var(--bg); color: var(--text); margin: 0; padding: 24px; line-height: 1.5; }
                    h1, h2 { margin-top: 0; }
                    .grid { display: grid; grid-template-columns: repeat(auto-fit, minmax(260px, 1fr)); gap: 16px; margin-bottom: 24px; }
                    .card { background: var(--card); border: 1px solid var(--border); border-radius: 10px; padding: 16px; }
                    .metric { font-size: 1.5rem; font-weight: 700; color: var(--accent); }
                    .muted { color: var(--muted); font-size: 0.9rem; }
                    table { width: 100%%; border-collapse: collapse; margin-top: 12px; }
                    th, td { text-align: left; padding: 10px 12px; border-bottom: 1px solid var(--border); font-size: 0.92rem; }
                    th { color: var(--muted); font-weight: 600; }
                    input, select { background: var(--bg); color: var(--text); border: 1px solid var(--border); border-radius: 6px; padding: 6px 10px; margin-right: 8px; }
                    pre { background: #020617; padding: 12px; border-radius: 8px; overflow-x: auto; font-size: 0.82rem; max-height: 320px; }
                  </style>
                </head>
                <body>
                  <h1>JevHarness Benchmark &amp; Decision Report</h1>
                  <div class="grid">
                    <div class="card">
                      <div class="muted">Paired Cost Diff (C vs B)</div>
                      <div class="metric">%s</div>
                      <div class="muted">n = %d pairs (95%% CI: &plusmn;$%.5f)</div>
                    </div>
                    <div class="card">
                      <div class="muted">Variant C Success Rate</div>
                      <div class="metric">%.1f%%</div>
                      <div class="muted">Cost/Success: $%.5f</div>
                    </div>
                    <div class="card">
                      <div class="muted">Variant C Cache Hit Rate</div>
                      <div class="metric">%.1f%%</div>
                      <div class="muted">P50: %d ms | P95: %d ms</div>
                    </div>
                  </div>

                  <div class="card" style="margin-bottom: 24px;">
                    <h2>Variant Summary</h2>
                    <table>
                      <thead>
                        <tr>
                          <th>Variant</th><th>Trials</th><th>Success Rate</th><th>Cost / Success</th>
                          <th>Cache Hit</th><th>P50 (ms)</th><th>P95 (ms)</th><th>Missed Tools</th><th>Perm Violations</th>
                        </tr>
                      </thead>
                      <tbody>
                        %s
                        %s
                        %s
                      </tbody>
                    </table>
                  </div>

                  <div class="card">
                    <h2>Decision Ledger Inspector (<span id="decCount">0</span> entries)</h2>
                    <div style="margin-bottom: 12px;">
                      <input id="filterInput" type="text" placeholder="Filter by taskId or model..." oninput="renderDecisions()" />
                    </div>
                    <div id="decisionList"></div>
                  </div>

                  <script>
                    const RUNS = %s;
                    const DECISIONS = %s;
                    function renderDecisions() {
                      const q = (document.getElementById('filterInput').value || '').toLowerCase();
                      const filtered = DECISIONS.filter(d => {
                        const txt = JSON.stringify(d).toLowerCase();
                        return !q || txt.includes(q);
                      });
                      document.getElementById('decCount').textContent = filtered.length;
                      const root = document.getElementById('decisionList');
                      root.innerHTML = filtered.slice(0, 50).map(d => `
                        <details style="margin-bottom:8px; border:1px solid var(--border); border-radius:6px; padding:8px;">
                          <summary>
                            <strong>${d.request.taskId}</strong> | tier=${d.validatedPlan.selectedTier} |
                            tools=${d.validatedPlan.toolPlan.selectedTools.map(t => t.name).join(', ')} |
                            status=${d.rawDecision.meta.status}
                          </summary>
                          <pre>${JSON.stringify(d, null, 2)}</pre>
                        </details>
                      `).join('');
                    }
                    renderDecisions();
                  </script>
                </body>
                </html>
                """.formatted(
                String.format(Locale.US, "%+.5f USD", cVsB.meanCostDiffUsd()),
                cVsB.pairs(),
                cVsB.ci95HalfWidthUsd(),
                sumC.successRate() * 100.0,
                Double.isInfinite(sumC.costPerSuccessUsd()) ? 0.0 : sumC.costPerSuccessUsd(),
                sumC.cacheHitRate() * 100.0,
                sumC.p50LatencyMs(),
                sumC.p95LatencyMs(),
                row(sumA),
                row(sumB),
                row(sumC),
                runsJson,
                decisionsJson
        );
    }

    private String row(PairedStats.VariantSummary s) {
        String cost = Double.isInfinite(s.costPerSuccessUsd())
                ? "N/A"
                : String.format(Locale.US, "$%.5f", s.costPerSuccessUsd());
        return String.format(
                Locale.US,
                "<tr><td>%s</td><td>%d</td><td>%.1f%%</td><td>%s</td><td>%.1f%%</td><td>%d</td><td>%d</td><td>%d</td><td>%d</td></tr>",
                s.variant(), s.trialCount(), s.successRate() * 100.0, cost,
                s.cacheHitRate() * 100.0, s.p50LatencyMs(), s.p95LatencyMs(),
                s.totalMissedTools(), s.totalPermissionViolations()
        );
    }
}
