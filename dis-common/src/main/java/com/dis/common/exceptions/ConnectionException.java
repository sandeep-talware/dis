package com.dis.common.exceptions;
public final class ConnectionException extends DisException {
    public ConnectionException(String message) { super(message); }
    public ConnectionException(String message, Throwable cause) { super(message, cause); }
}
