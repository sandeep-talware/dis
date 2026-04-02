package com.dis.common.exception;

/**
 * Base runtime exception for the Database Intelligence System.
 *
 * <p>All DIS-specific exceptions extend this class, enabling callers to catch
 * any platform error with a single {@code catch (DisException e)} block, or to
 * handle subtypes individually for fine-grained error responses.
 *
 * <p>Each instance carries an {@code errorCode} string (e.g. {@code "CONN_001"},
 * {@code "AI_002"}) that the REST layer includes in the JSON error body.  This
 * code can be used by the frontend to display localised error messages without
 * parsing the English message text.
 *
 * @since 1.0.0
 */
public class DisException extends RuntimeException {

    /** Machine-readable error code included in API error responses. */
    private final String errorCode;

    /**
     * Constructs a {@code DisException} with a message and error code.
     *
     * @param errorCode machine-readable code, e.g. {@code "CONN_001"}
     * @param message   human-readable description
     */
    public DisException(String errorCode, String message) {
        super(message);
        this.errorCode = (errorCode != null) ? errorCode : "DIS_000";
    }

    /**
     * Constructs a {@code DisException} with a message, error code, and cause.
     *
     * @param errorCode machine-readable code
     * @param message   human-readable description
     * @param cause     originating exception
     */
    public DisException(String errorCode, String message, Throwable cause) {
        super(message, cause);
        this.errorCode = (errorCode != null) ? errorCode : "DIS_000";
    }

    /**
     * Returns the machine-readable error code for this exception.
     *
     * @return error code string, never {@code null}
     */
    public String getErrorCode() { return errorCode; }
}
