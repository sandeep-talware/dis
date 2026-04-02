package com.dis.tools.exception;

/**
 * Thrown by {@link com.dis.tools.api.Tool#execute} when an unrecoverable error
 * prevents the tool from producing any result.
 *
 * <p>Distinguishable from a recoverable failure (e.g. empty result set) which
 * should be expressed as {@link com.dis.tools.api.ToolResult#failure} instead.
 *
 * <p>The REST exception handler in {@code dis-api} maps this exception to an
 * HTTP 422 Unprocessable Entity response with the tool name and message in the
 * error body.
 *
 * @since 1.0.0
 */
public class ToolExecutionException extends RuntimeException {

    /** Name of the tool that threw this exception. */
    private final String toolName;

    /**
     * Constructs a {@code ToolExecutionException} with a diagnostic message.
     *
     * @param message human-readable error description
     */
    public ToolExecutionException(String message) {
        super(message);
        this.toolName = null;
    }

    /**
     * Constructs a {@code ToolExecutionException} with a tool name and message.
     *
     * @param toolName name of the tool that failed
     * @param message  human-readable error description
     */
    public ToolExecutionException(String toolName, String message) {
        super(message);
        this.toolName = toolName;
    }

    /**
     * Constructs a {@code ToolExecutionException} with a tool name, message, and cause.
     *
     * @param toolName name of the tool that failed
     * @param message  human-readable error description
     * @param cause    underlying exception
     */
    public ToolExecutionException(String toolName, String message, Throwable cause) {
        super(message, cause);
        this.toolName = toolName;
    }

    /**
     * Returns the name of the tool that failed, or {@code null} if not set.
     *
     * @return tool name
     */
    public String getToolName() { return toolName; }
}
