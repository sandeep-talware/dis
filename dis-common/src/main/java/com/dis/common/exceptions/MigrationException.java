package com.dis.common.exceptions;
public final class MigrationException extends DisException {
    public MigrationException(String message) { super(message); }
    public MigrationException(String message, Throwable cause) { super(message, cause); }
}
