package com.dis.common.exception;

/**
 * Thrown when any stage of the cross-database migration pipeline fails
 * in a non-recoverable way.
 *
 * <p>Stages that may throw this exception:
 * <ul>
 *   <li>Schema extraction from the source database</li>
 *   <li>DDL dialect translation</li>
 *   <li>Schema creation on the target database</li>
 *   <li>Data transfer (bulk copy)</li>
 *   <li>Post-migration validation</li>
 * </ul>
 *
 * <p>Error code prefix: {@code MIG_}.
 *
 * @since 1.0.0
 */
public class MigrationException extends DisException {

    /** Standard error code for general migration failures. */
    public static final String ERROR_CODE = "MIG_001";

    /**
     * Constructs a {@code MigrationException} with a message.
     *
     * @param message description of the failure
     */
    public MigrationException(String message) {
        super(ERROR_CODE, message);
    }

    /**
     * Constructs a {@code MigrationException} with a message and cause.
     *
     * @param message description of the failure
     * @param cause   originating exception
     */
    public MigrationException(String message, Throwable cause) {
        super(ERROR_CODE, message, cause);
    }

    /**
     * Constructs a {@code MigrationException} with a custom error code.
     *
     * @param errorCode sub-code (e.g. {@code "MIG_002"} for transfer failure)
     * @param message   description of the failure
     * @param cause     originating exception
     */
    public MigrationException(String errorCode, String message, Throwable cause) {
        super(errorCode, message, cause);
    }
}
