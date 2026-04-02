package com.dis.common.exception;

/**
 * Thrown when the {@code ToolRegistry} cannot find a tool matching the name
 * resolved by the AI intent engine.
 *
 * <p>This typically indicates a mismatch between the AI system prompt
 * (which lists available tool names) and the registered tool set — usually
 * caused by a typo in the prompt or a missing {@code @Component} annotation
 * on a tool implementation.
 *
 * <p>Error code prefix: {@code TOOL_}.
 *
 * @since 1.0.0
 */
public class ToolNotFoundException extends DisException {

    /** Standard error code for missing tools. */
    public static final String ERROR_CODE = "TOOL_001";

    /**
     * Constructs a {@code ToolNotFoundException} for a specific tool name.
     *
     * @param toolName the name returned by the AI that was not found
     */
    public ToolNotFoundException(String toolName) {
        super(ERROR_CODE, "No tool registered with name: '" + toolName + "'");
    }
}
