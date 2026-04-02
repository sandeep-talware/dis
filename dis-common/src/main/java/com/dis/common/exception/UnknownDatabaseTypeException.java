package com.dis.common.exception;

/**
 * Thrown by {@link com.dis.common.enums.DatabaseType#fromString(String)} when
 * the provided string does not match any supported database engine identifier.
 *
 * <p>Error code prefix: {@code DB_}.
 *
 * @since 1.0.0
 */
public class UnknownDatabaseTypeException extends DisException {

    /** Standard error code for unsupported database types. */
    public static final String ERROR_CODE = "DB_001";

    /**
     * Constructs an {@code UnknownDatabaseTypeException} with the unrecognised value.
     *
     * @param message diagnostic message (typically includes the unrecognised value)
     */
    public UnknownDatabaseTypeException(String message) {
        super(ERROR_CODE, message);
    }
}
