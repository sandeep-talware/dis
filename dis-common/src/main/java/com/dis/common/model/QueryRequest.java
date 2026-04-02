package com.dis.common.model;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;
import java.util.Collections;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Immutable record representing a single natural-language query request
 * submitted by the user through the chat interface.
 *
 * <p>A {@code QueryRequest} is created by the REST layer (from the JSON body)
 * and passed through the AI intent engine into the tool registry for execution.
 * The {@code sessionId} groups all requests within a single browser/client session;
 * the {@code connectionId} identifies which {@link ConnectionProfile} to target.
 *
 * <p>The {@code context} map carries optional UI-level hints (e.g. the currently
 * selected schema, active filters, or any user preferences) that the AI prompt
 * builder may inject into the Gemini system prompt for better SQL accuracy.
 *
 * @param sessionId            Unique identifier for the user's session (UUID string).
 *                             Used to group history entries for the same client.
 * @param connectionId         References a {@link ConnectionProfile#id()} that
 *                             this query should be executed against.
 * @param naturalLanguageQuery The raw user input, e.g. "Show me top 10 orders by value".
 * @param context              Optional key-value pairs providing query context
 *                             (e.g. {@code {"schema": "sales", "limit": "50"}}).
 *                             Never {@code null}; defaults to an empty map.
 * @param timestamp            Time the request was created; defaults to {@link Instant#now()}
 *                             if not supplied.
 *
 * @since 1.0.0
 */
public record QueryRequest(

    @NotBlank(message = "sessionId must not be blank")
    String sessionId,

    @NotBlank(message = "connectionId must not be blank")
    String connectionId,

    @NotBlank(message = "naturalLanguageQuery must not be blank")
    String naturalLanguageQuery,

    Map<String, String> context,   // optional; never null after construction

    @NotNull(message = "timestamp must not be null")
    Instant timestamp

) {

    // ── Compact Constructor ─────────────────────────────────────────────────

    /**
     * Compact constructor — normalises and validates all fields.
     *
     * <ul>
     *   <li>Generates a random {@code sessionId} if blank.</li>
     *   <li>Trims {@code connectionId} and {@code naturalLanguageQuery}.</li>
     *   <li>Defaults {@code context} to an empty unmodifiable map.</li>
     *   <li>Defaults {@code timestamp} to {@link Instant#now()}.</li>
     * </ul>
     */
    public QueryRequest {
        sessionId            = (sessionId == null || sessionId.isBlank())
                               ? UUID.randomUUID().toString()
                               : sessionId.trim();
        connectionId         = requireNonBlank(connectionId, "connectionId");
        naturalLanguageQuery = requireNonBlank(naturalLanguageQuery, "naturalLanguageQuery");
        context              = (context != null)
                               ? Collections.unmodifiableMap(context)
                               : Collections.emptyMap();
        timestamp            = Objects.requireNonNullElseGet(timestamp, Instant::now);
    }

    // ── Factory Methods ─────────────────────────────────────────────────────

    /**
     * Creates a minimal {@code QueryRequest} with a fresh session ID and the
     * current timestamp.  Useful for programmatic or test construction.
     *
     * @param connectionId         target connection profile id
     * @param naturalLanguageQuery user's natural-language input
     * @return new {@code QueryRequest}
     */
    public static QueryRequest of(String connectionId, String naturalLanguageQuery) {
        return new QueryRequest(
            UUID.randomUUID().toString(),
            connectionId,
            naturalLanguageQuery,
            Collections.emptyMap(),
            Instant.now()
        );
    }

    /**
     * Creates a {@code QueryRequest} with an explicit session ID (for session continuity).
     *
     * @param sessionId            existing session identifier
     * @param connectionId         target connection profile id
     * @param naturalLanguageQuery user's natural-language input
     * @param context              additional hint key-value pairs
     * @return new {@code QueryRequest}
     */
    public static QueryRequest of(
        String sessionId,
        String connectionId,
        String naturalLanguageQuery,
        Map<String, String> context
    ) {
        return new QueryRequest(sessionId, connectionId, naturalLanguageQuery, context, Instant.now());
    }

    // ── Private Helpers ─────────────────────────────────────────────────────

    private static String requireNonBlank(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Field '" + field + "' must not be null or blank");
        }
        return value.trim();
    }
}
