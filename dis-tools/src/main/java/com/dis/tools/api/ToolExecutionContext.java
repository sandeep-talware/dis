package com.dis.tools.api;

import com.dis.adapter.api.DatabaseAdapter;
import com.dis.common.model.ConnectionProfile;

import java.util.Collections;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Immutable context object passed to every {@link Tool#execute} call.
 *
 * <p>Bundles all runtime inputs that a tool may need:
 * <ul>
 *   <li>A ready-to-use {@link DatabaseAdapter} backed by a HikariCP pool.</li>
 *   <li>The resolved {@link ConnectionProfile} (credentials already decrypted).</li>
 *   <li>The parameter map parsed from the AI intent JSON.</li>
 *   <li>The original natural-language query for logging / explanation generation.</li>
 * </ul>
 *
 * <p>Tools must treat this object as read-only — modifying the parameters map
 * or the adapter state outside of its intended methods is not permitted.
 *
 * @param sessionId         Unique identifier of the client session.
 * @param adapter           Active database adapter, ready for queries.
 * @param connectionProfile The connection profile the adapter was created from.
 * @param parameters        Parameter map from the AI intent router; never {@code null}.
 * @param originalQuery     The raw natural-language query that triggered this execution.
 *
 * @since 1.0.0
 */
public record ToolExecutionContext(
    String            sessionId,
    DatabaseAdapter   adapter,
    ConnectionProfile connectionProfile,
    Map<String, Object> parameters,
    String            originalQuery
) {

    /** Compact constructor — validates mandatory fields and wraps parameters. */
    public ToolExecutionContext {
        Objects.requireNonNull(adapter,           "adapter must not be null");
        Objects.requireNonNull(connectionProfile, "connectionProfile must not be null");
        parameters = (parameters != null)
            ? Collections.unmodifiableMap(parameters)
            : Collections.emptyMap();
    }

    // ── Parameter access helpers ─────────────────────────────────────────────

    /**
     * Retrieves a required parameter value as a {@link String}.
     *
     * @param name parameter name
     * @return string value
     * @throws com.dis.tools.exception.ToolExecutionException if the parameter is absent
     */
    public String requireString(String name) {
        Object val = parameters.get(name);
        if (val == null || val.toString().isBlank()) {
            throw new com.dis.tools.exception.ToolExecutionException(
                "Required parameter '" + name + "' is missing or blank");
        }
        return val.toString().trim();
    }

    /**
     * Retrieves an optional string parameter, returning {@code defaultValue} if absent.
     *
     * @param name         parameter name
     * @param defaultValue fallback value
     * @return parameter value or default
     */
    public String getString(String name, String defaultValue) {
        Object val = parameters.get(name);
        if (val == null || val.toString().isBlank()) return defaultValue;
        return val.toString().trim();
    }

    /**
     * Retrieves an optional integer parameter, returning {@code defaultValue} if absent.
     *
     * @param name         parameter name
     * @param defaultValue fallback value
     * @return integer value or default
     */
    public int getInt(String name, int defaultValue) {
        Object val = parameters.get(name);
        if (val == null) return defaultValue;
        if (val instanceof Number n) return n.intValue();
        try { return Integer.parseInt(val.toString().trim()); }
        catch (NumberFormatException e) { return defaultValue; }
    }

    /**
     * Retrieves an optional boolean parameter, returning {@code defaultValue} if absent.
     *
     * @param name         parameter name
     * @param defaultValue fallback value
     * @return boolean value or default
     */
    public boolean getBoolean(String name, boolean defaultValue) {
        Object val = parameters.get(name);
        if (val == null) return defaultValue;
        if (val instanceof Boolean b) return b;
        return Boolean.parseBoolean(val.toString().trim());
    }

    /**
     * Returns the parameter value wrapped in an {@link Optional}.
     *
     * @param name parameter name
     * @return optional value
     */
    public Optional<Object> getOptional(String name) {
        return Optional.ofNullable(parameters.get(name));
    }
}
