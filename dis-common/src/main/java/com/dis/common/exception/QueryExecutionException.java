package com.dis.common.exception;

/**
 * Thrown when a SQL query fails to execute against the target database,
 * or when the result-mapping step encounters an unrecoverable error.
 *
 * <p>Error code prefix: {@code QRY_}.
 *
 * @since 1.0.0
 */
public class QueryExecutionException extends DisException {

    /** Standard error code for query execution failures. */
    public static final String ERROR_CODE = "QRY_001";

    /** The SQL statement that caused the failure; may be {@code null}. */
    private final String failedSql;

    /**
     * Constructs a {@code QueryExecutionException} with a message and the
     * SQL that failed.
     *
     * @param message   diagnostic message
     * @param failedSql the SQL statement that was attempted
     */
    public QueryExecutionException(String message, String failedSql) {
        super(ERROR_CODE, message);
        this.failedSql = failedSql;
    }

    /**
     * Constructs a {@code QueryExecutionException} with a message, SQL, and cause.
     *
     * @param message   diagnostic message
     * @param failedSql the SQL statement that was attempted
     * @param cause     underlying JDBC / Spring exception
     */
    public QueryExecutionException(String message, String failedSql, Throwable cause) {
        super(ERROR_CODE, message, cause);
        this.failedSql = failedSql;
    }

    /**
     * Returns the SQL statement that caused the failure.
     *
     * @return failed SQL, or {@code null} if not available
     */
    public String getFailedSql() { return failedSql; }
}
