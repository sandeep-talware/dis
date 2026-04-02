package com.dis.config.model;

/**
 * Immutable result of a database connection test performed by
 * {@link com.dis.config.manager.ConnectionProfileManager#testConnection(String)}.
 *
 * <p>The {@code driverVersion} field carries the JDBC driver's reported
 * version string (e.g. {@code "Oracle JDBC 23.4.0.24.05"}) which helps
 * diagnose compatibility issues without needing access to the server logs.
 *
 * @param success        {@code true} if the connection was established successfully.
 * @param message        Human-readable status message.  On failure this contains
 *                       the diagnostic error description.
 * @param responseTimeMs Round-trip time in milliseconds from connection open to
 *                       first heartbeat query response.  {@code -1} if the test
 *                       failed before a connection was established.
 * @param driverVersion  JDBC driver version string reported by the driver.
 *                       {@code null} if the connection failed.
 *
 * @since 1.0.0
 */
public record ConnectionTestResult(
    boolean success,
    String  message,
    long    responseTimeMs,
    String  driverVersion      // nullable on failure
) {

    // ── Factory Methods ─────────────────────────────────────────────────────

    /**
     * Creates a successful test result.
     *
     * @param responseTimeMs measured round-trip latency in ms
     * @param driverVersion  JDBC driver version string
     * @return successful result
     */
    public static ConnectionTestResult ok(long responseTimeMs, String driverVersion) {
        return new ConnectionTestResult(
            true,
            "Connection successful (" + responseTimeMs + " ms)",
            responseTimeMs,
            driverVersion
        );
    }

    /**
     * Creates a failed test result.
     *
     * @param errorMessage diagnostic error description
     * @return failed result with {@code responseTimeMs = -1} and no driver version
     */
    public static ConnectionTestResult failure(String errorMessage) {
        return new ConnectionTestResult(false, errorMessage, -1L, null);
    }

    /**
     * Creates a failed test result with a cause.
     *
     * @param errorMessage diagnostic error description
     * @param cause        underlying exception whose message is appended
     * @return failed result
     */
    public static ConnectionTestResult failure(String errorMessage, Throwable cause) {
        String detail = cause != null ? errorMessage + ": " + cause.getMessage() : errorMessage;
        return new ConnectionTestResult(false, detail, -1L, null);
    }
}
