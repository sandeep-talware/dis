package com.dis.common.exceptions;
public final class QueryException extends DisException {
    public QueryException(String message) { super(message); }
    public QueryException(String message, Throwable cause) { super(message, cause); }
}
