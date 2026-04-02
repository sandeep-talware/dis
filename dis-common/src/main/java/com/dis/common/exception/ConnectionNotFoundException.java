package com.dis.common.exception;

/**
 * Thrown when a requested {@code ConnectionProfile} cannot be found by its ID
 * in the profile loader or the H2 connection registry.
 *
 * <p>Error code prefix: {@code CONN_}.
 *
 * @since 1.0.0
 */
public class ConnectionNotFoundException extends DisException {

    /** Standard error code for missing connection profiles. */
    public static final String ERROR_CODE = "CONN_001";

    /**
     * Constructs a {@code ConnectionNotFoundException} for a specific connection ID.
     *
     * @param connectionId the ID that was not found
     */
    public ConnectionNotFoundException(String connectionId) {
        super(ERROR_CODE, "Connection profile not found with id: '" + connectionId + "'");
    }

    /**
     * Constructs a {@code ConnectionNotFoundException} with a custom message.
     *
     * @param connectionId the ID that was not found
     * @param cause        originating exception (e.g. YAML parse error)
     */
    public ConnectionNotFoundException(String connectionId, Throwable cause) {
        super(ERROR_CODE, "Connection profile not found with id: '" + connectionId + "'", cause);
    }
}
