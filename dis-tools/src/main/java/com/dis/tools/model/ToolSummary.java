package com.dis.tools.model;

import com.dis.tools.api.ToolParameterSchema;

/**
 * Credential-free, serialisable summary of a registered {@link com.dis.tools.api.Tool}.
 *
 * <p>Returned by {@link com.dis.tools.registry.ToolRegistry#listTools()} and
 * surfaced via the {@code GET /api/v1/tools} endpoint.  The React frontend uses
 * this record to render the tool palette and generate parameter input forms.
 *
 * @param name        Unique tool identifier (e.g. {@code "get_objects"}).
 * @param description One-to-two sentence description for display and AI prompts.
 * @param schema      Full parameter schema for validation and form rendering.
 * @param isBuiltIn   {@code true} for tools shipped with DIS;
 *                    {@code false} for externally loaded plugin tools.
 *
 * @since 1.0.0
 */
public record ToolSummary(
    String              name,
    String              description,
    ToolParameterSchema schema,
    boolean             isBuiltIn
) {

    /**
     * Creates a summary from a {@link com.dis.tools.api.Tool} instance.
     *
     * @param tool      the tool to summarise
     * @param isBuiltIn whether this tool is a built-in
     * @return populated summary record
     */
    public static ToolSummary from(com.dis.tools.api.Tool tool, boolean isBuiltIn) {
        return new ToolSummary(tool.getName(), tool.getDescription(),
            tool.getParameterSchema(), isBuiltIn);
    }
}
