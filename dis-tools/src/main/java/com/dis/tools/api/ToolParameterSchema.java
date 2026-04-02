package com.dis.tools.api;

import java.util.Collections;
import java.util.List;

/**
 * Describes the full parameter contract for a {@link Tool}.
 *
 * <p>Exposed via the {@code /api/v1/tools} endpoint so the React frontend
 * can render dynamic parameter forms.  Also injected into the Gemini system
 * prompt so the AI model can generate correctly-structured tool calls.
 *
 * @param required    Parameters that must be present in every invocation.
 *                    The tool's execute method throws if any are missing.
 * @param optional    Parameters that may be omitted; each carries a
 *                    {@link ToolParameter#defaultValue()} used as a fallback.
 * @param exampleJson A compact JSON string showing a valid parameter map
 *                    for this tool, used in the AI prompt for few-shot guidance.
 *
 * @since 1.0.0
 */
public record ToolParameterSchema(
    List<ToolParameter> required,
    List<ToolParameter> optional,
    String              exampleJson
) {

    /** Compact constructor — wraps lists as unmodifiable. */
    public ToolParameterSchema {
        required    = required    != null ? Collections.unmodifiableList(required)    : Collections.emptyList();
        optional    = optional    != null ? Collections.unmodifiableList(optional)    : Collections.emptyList();
        exampleJson = exampleJson != null ? exampleJson : "{}";
    }

    /**
     * Creates a schema with only required parameters and no example JSON.
     *
     * @param required list of required parameters
     * @return schema with empty optional list
     */
    public static ToolParameterSchema of(List<ToolParameter> required) {
        return new ToolParameterSchema(required, Collections.emptyList(), "{}");
    }

    /**
     * Creates a fully-specified schema.
     *
     * @param required    required parameters
     * @param optional    optional parameters
     * @param exampleJson example JSON invocation
     * @return schema record
     */
    public static ToolParameterSchema of(
        List<ToolParameter> required,
        List<ToolParameter> optional,
        String exampleJson
    ) {
        return new ToolParameterSchema(required, optional, exampleJson);
    }

    /**
     * Returns all parameters (required + optional) as a single flat list.
     *
     * @return combined list, required first
     */
    public List<ToolParameter> allParameters() {
        return java.util.stream.Stream.concat(required.stream(), optional.stream()).toList();
    }
}
