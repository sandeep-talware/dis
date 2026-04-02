package com.dis.tools.api;

import jakarta.validation.constraints.NotBlank;

/**
 * Describes a single parameter accepted by a {@link Tool}.
 *
 * <p>Used both for documentation (surfaced via the {@code /api/v1/tools} endpoint)
 * and for runtime validation inside each tool's {@code execute} method.
 *
 * @param name         Parameter name as it must appear in
 *                     {@link ToolExecutionContext#parameters()}.
 * @param type         JSON-schema-style type string:
 *                     {@code "string"}, {@code "integer"}, {@code "boolean"},
 *                     {@code "object"}, {@code "array"}.
 * @param description  Human-readable explanation of what the parameter controls.
 * @param defaultValue Default value applied when the parameter is absent.
 *                     {@code null} for required parameters.
 *
 * @since 1.0.0
 */
public record ToolParameter(
    @NotBlank String name,
    @NotBlank String type,
    @NotBlank String description,
    Object         defaultValue   // null for required parameters
) {

    /**
     * Creates a required parameter with no default value.
     *
     * @param name        parameter name
     * @param type        JSON-schema type
     * @param description human-readable description
     * @return required {@code ToolParameter}
     */
    public static ToolParameter required(String name, String type, String description) {
        return new ToolParameter(name, type, description, null);
    }

    /**
     * Creates an optional parameter with a default value.
     *
     * @param name         parameter name
     * @param type         JSON-schema type
     * @param description  human-readable description
     * @param defaultValue value to use when the parameter is absent
     * @return optional {@code ToolParameter}
     */
    public static ToolParameter optional(String name, String type, String description, Object defaultValue) {
        return new ToolParameter(name, type, description, defaultValue);
    }

    /**
     * Returns {@code true} if this parameter has no default value (i.e. is required).
     *
     * @return {@code true} for required parameters
     */
    public boolean isRequired() { return defaultValue == null; }
}
