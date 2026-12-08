package com.jevharness.benchmark.variant;

/**
 * Benchmark variants:
 * <ul>
 *   <li>{@code A_ALL_TOOLS}: All authorized tools, static prompt, single model</li>
 *   <li>{@code B_TOOL_SEARCH}: Tool-search / rule routing with provider caching</li>
 *   <li>{@code C_JEV_HARNESS}: Batched JevHarness decision plan with monotonic session cache</li>
 * </ul>
 */
public enum VariantType {
    A_ALL_TOOLS,
    B_TOOL_SEARCH,
    C_JEV_HARNESS
}
