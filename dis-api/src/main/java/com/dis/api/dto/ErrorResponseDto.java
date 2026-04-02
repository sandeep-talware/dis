package com.dis.api.dto;

import java.time.Instant;
import java.util.UUID;

/**
 * Consistent error response envelope returned by
 * {@link com.dis.api.handler.GlobalExceptionHandler} for every error.
 *
 * <p>The {@code traceId} field allows correlating a client-reported error
 * with server logs without exposing internal stack traces.
 *
 * @param timestamp ISO-8601 instant when the error occurred.
 * @param status    HTTP status code.
 * @param error     Short error code string (e.g. {@code "NOT_FOUND"}).
 * @param message   Human-readable description safe to show to the user.
 * @param path      Request URI path that triggered the error.
 * @param traceId   Random UUID for log correlation.
 */
public record ErrorResponseDto(
    String  timestamp,
    int     status,
    String  error,
    String  message,
    String  path,
    String  traceId
) {
    /**
     * Factory method — auto-populates timestamp and traceId.
     *
     * @param status  HTTP status code
     * @param error   error code
     * @param message user-safe description
     * @param path    request path
     * @return populated error response
     */
    public static ErrorResponseDto of(int status, String error, String message, String path) {
        return new ErrorResponseDto(
            Instant.now().toString(),
            status, error, message, path,
            UUID.randomUUID().toString()
        );
    }
}
