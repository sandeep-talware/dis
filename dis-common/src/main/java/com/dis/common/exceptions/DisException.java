package com.dis.common.exceptions;
/** Sealed base exception — every DIS exception is a permitted subtype. */
public sealed class DisException extends RuntimeException
    permits ConnectionException, QueryException, AiException, ConfigException, MigrationException {
    public DisException(String message) { super(message); }
    public DisException(String message, Throwable cause) { super(message, cause); }
}
