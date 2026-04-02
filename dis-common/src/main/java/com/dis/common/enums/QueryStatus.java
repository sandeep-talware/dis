package com.dis.common.enums;

/**
 * Lifecycle status of a single query execution request.
 *
 * <p>State transitions:
 * <pre>
 *   PENDING → SUCCESS
 *   PENDING → FAILED
 *   PENDING → PARTIAL   (rows returned but query was truncated / soft-errored)
 * </pre>
 *
 * @since 1.0.0
 */
public enum QueryStatus {

    /**
     * The query has been received and queued but has not yet been executed.
     */
    PENDING,

    /**
     * The query completed successfully and all requested rows were returned.
     */
    SUCCESS,

    /**
     * The query returned some rows but was truncated by the row-limit guard
     * or encountered a non-fatal warning during execution.
     */
    PARTIAL,

    /**
     * The query failed with an error.  The {@code error} field on
     * {@code QueryResult} will contain the diagnostic message.
     */
    FAILED
}
