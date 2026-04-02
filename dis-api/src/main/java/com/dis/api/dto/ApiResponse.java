package com.dis.api.dto;

import java.time.Instant;

/**
 * Generic success response envelope.
 *
 * <p>Used by endpoints that return a single item wrapped in a consistent
 * JSON envelope with metadata. Collection endpoints return the list directly
 * for simplicity.
 *
 * @param <T>       payload type
 * @param success   always {@code true} for this envelope
 * @param data      the response payload
 * @param timestamp response timestamp
 * @param message   optional human-readable status message
 */
public record ApiResponse<T>(
    boolean success,
    T       data,
    String  timestamp,
    String  message
) {
    public static <T> ApiResponse<T> ok(T data) {
        return new ApiResponse<>(true, data, Instant.now().toString(), null);
    }

    public static <T> ApiResponse<T> ok(T data, String message) {
        return new ApiResponse<>(true, data, Instant.now().toString(), message);
    }
}
