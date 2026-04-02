package com.dis.tools.api;

import com.dis.tools.exception.ToolExecutionException;

/**
 * Core SPI for the DIS tool framework — the Strategy + Plugin contract.
 *
 * <h2>Registering a tool</h2>
 * <p>Annotate the implementation with {@code @Component} and it is
 * auto-discovered by {@link com.dis.tools.registry.ToolRegistry} via Spring's
 * {@code List<Tool>} injection.  No other wiring is required.
 *
 * <h2>Plugin tools (external JARs)</h2>
 * <p>Tools packaged in external JARs must be registered in
 * {@code META-INF/services/com.dis.tools.api.Tool}.
 * The registry will discover them via {@link java.util.ServiceLoader}.
 *
 * <h2>Statefulness rule</h2>
 * <p>Implementations <strong>must be stateless</strong>.  All per-request
 * state must come exclusively from the {@link ToolExecutionContext} parameter.
 * Never declare instance variables to hold request data.
 *
 * <h2>Example</h2>
 * <pre>{@code
 * \@Component
 * public class MyCustomTool implements Tool {
 *     \@Override public String getName() { return "my_custom"; }
 *     \@Override public String getDescription() { return "Does something useful."; }
 *
 *     \@Override public ToolParameterSchema getParameterSchema() {
 *         return ToolParameterSchema.of(
 *             List.of(ToolParameter.required("target", "string", "Target entity name")),
 *             List.of(ToolParameter.optional("limit", "integer", "Row limit", 10)),
 *             "{\"target\":\"orders\",\"limit\":10}"
 *         );
 *     }
 *
 *     \@Override public ToolResult execute(ToolExecutionContext ctx) {
 *         String target = ctx.requireString("target");
 *         int limit = ctx.getInt("limit", 10);
 *         // ... delegate to ctx.adapter() ...
 *         return ToolResult.success(getName(), result, "Found " + rows + " rows.");
 *     }
 * }
 * }</pre>
 *
 * @since 1.0.0
 */
public interface Tool {

    /**
     * Returns the unique, stable identifier for this tool.
     * Must be lowercase with underscores (e.g. {@code "get_objects"}).
     * This is the name the AI uses in its JSON intent output.
     *
     * @return tool name; never {@code null} or blank
     */
    String getName();

    /**
     * Returns a concise one-to-two sentence description injected into the
     * Gemini system prompt so the AI can decide when to use this tool.
     *
     * @return human-readable description; never {@code null}
     */
    String getDescription();

    /**
     * Returns the parameter schema for this tool, used for:
     * <ul>
     *   <li>Runtime validation inside {@link #execute}.</li>
     *   <li>Dynamic form rendering in the React UI.</li>
     *   <li>Few-shot examples in the AI prompt.</li>
     * </ul>
     *
     * @return non-null parameter schema
     */
    ToolParameterSchema getParameterSchema();

    /**
     * Executes the tool with the provided context.
     *
     * <p>Implementations must:
     * <ol>
     *   <li>Validate all required parameters using {@link ToolExecutionContext#requireString}
     *       (and similar helpers) — never assume parameters are present.</li>
     *   <li>Be stateless — use only {@code context} for per-request state.</li>
     *   <li>Return {@link ToolResult#failure} rather than throwing for recoverable
     *       errors (e.g. query returns no rows).  Throw
     *       {@link ToolExecutionException} only for unrecoverable errors.</li>
     * </ol>
     *
     * @param context execution context with adapter, profile, and parameters
     * @return tool result; never {@code null}
     * @throws ToolExecutionException if an unrecoverable error occurs
     */
    ToolResult execute(ToolExecutionContext context) throws ToolExecutionException;

    /**
     * Returns {@code true} if this tool should handle the given tool name.
     *
     * <p>The default implementation compares {@code getName().equals(toolName)}.
     * Override for tools that handle multiple aliases.
     *
     * @param toolName the name from the AI intent output
     * @return {@code true} if this tool accepts the name
     */
    default boolean canHandle(String toolName) {
        return getName().equals(toolName);
    }
}
