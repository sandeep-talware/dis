package com.dis.common.model;

import com.dis.common.enums.DatabaseType;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.util.Collections;
import java.util.Map;
import java.util.Objects;

/**
 * Immutable representation of a single database connection profile as loaded
 * from a YAML credential file.
 *
 * <p>Passwords are stored in AES-256-GCM encrypted form ({@code encryptedPassword})
 * and are decrypted only at connection-pool creation time by
 * {@code CredentialEncryptor}.  The decrypted value is <strong>never</strong>
 * held in this record or serialised to JSON.
 *
 * <p>Compact constructor enforces all invariants so callers can trust that
 * any non-null {@code ConnectionProfile} is already valid.
 *
 * <p>Example YAML mapping:
 * <pre>{@code
 * - id: pg-analytics
 *   name: "PostgreSQL Analytics"
 *   type: POSTGRESQL
 *   host: db.corp.internal
 *   port: 5432
 *   database: analytics
 *   username: app_user
 *   encryptedPassword: "ENC(base64...)"
 * }</pre>
 *
 * @param id                Unique identifier within a profile file (e.g. {@code "pg-analytics"}).
 * @param name              Human-readable display name shown in the UI.
 * @param type              Target database engine; determines adapter selection.
 * @param host              Hostname or IP address of the database server.
 * @param port              TCP port; must be in range [1, 65535].
 * @param database          Database name, Oracle service name, or catalog identifier.
 * @param username          Login username for the target database.
 * @param encryptedPassword AES-256-GCM encrypted password in {@code ENC(base64)} format.
 * @param schemaName        Default schema/owner to use for unqualified object references.
 *                          May be {@code null} if the DB default is acceptable.
 * @param extraProperties   Optional driver-level properties (e.g. {@code ssl=true}).
 *                          Stored as an unmodifiable map.
 * @param sourceFile        Absolute path of the YAML file this profile was loaded from.
 *
 * @since 1.0.0
 */
public record ConnectionProfile(

    @NotBlank(message = "Connection id must not be blank")
    String id,

    @NotBlank(message = "Connection name must not be blank")
    String name,

    @NotNull(message = "DatabaseType must not be null")
    DatabaseType type,

    @NotBlank(message = "Host must not be blank")
    String host,

    @Min(value = 1,     message = "Port must be >= 1")
    @Max(value = 65535, message = "Port must be <= 65535")
    int port,

    @NotBlank(message = "Database / service name must not be blank")
    String database,

    @NotBlank(message = "Username must not be blank")
    String username,

    @NotBlank(message = "Encrypted password must not be blank")
    String encryptedPassword,

    String schemaName,                     // nullable — DB default used when absent

    Map<String, String> extraProperties,   // driver properties; never null after construction

    @NotBlank(message = "Source file path must not be blank")
    String sourceFile

) {

    // ── Compact Constructor ─────────────────────────────────────────────────

    /**
     * Compact canonical constructor that normalises and validates all fields.
     *
     * <ul>
     *   <li>Trims whitespace from all string fields.</li>
     *   <li>Replaces a {@code null} extraProperties map with an empty unmodifiable map.</li>
     *   <li>Validates mandatory string fields are non-blank after trimming.</li>
     *   <li>Validates port is in the legal TCP range.</li>
     * </ul>
     *
     * @throws IllegalArgumentException if any mandatory field is blank or port is out of range
     */
    public ConnectionProfile {
        id                = requireNonBlank(id,                "id");
        name              = requireNonBlank(name,              "name");
        Objects.requireNonNull(type, "DatabaseType must not be null");
        host              = requireNonBlank(host,              "host");
        if (port < 1 || port > 65535) {
            throw new IllegalArgumentException("Port must be in range [1, 65535], got: " + port);
        }
        database          = requireNonBlank(database,          "database");
        username          = requireNonBlank(username,          "username");
        encryptedPassword = requireNonBlank(encryptedPassword, "encryptedPassword");
        sourceFile        = requireNonBlank(sourceFile,        "sourceFile");
        // Normalise optional fields
        schemaName        = (schemaName != null && !schemaName.isBlank()) ? schemaName.trim() : null;
        extraProperties   = (extraProperties != null)
            ? Collections.unmodifiableMap(extraProperties)
            : Collections.emptyMap();
    }

    // ── Convenience Methods ─────────────────────────────────────────────────

    /**
     * Builds and returns the JDBC URL for this profile using the driver URL
     * template defined in {@link DatabaseType}.
     *
     * @return ready-to-use JDBC connection URL
     */
    public String buildJdbcUrl() {
        return type.buildJdbcUrl(host, port, database);
    }

    /**
     * Returns {@code true} if this profile has an explicit schema override.
     *
     * @return {@code true} when {@code schemaName} is non-null and non-blank
     */
    public boolean hasSchemaOverride() {
        return schemaName != null && !schemaName.isBlank();
    }

    /**
     * Returns a redacted string representation suitable for logging.
     * The encrypted password is masked to prevent accidental credential exposure.
     *
     * @return log-safe summary string
     */
    public String toLogSafeString() {
        return "ConnectionProfile{id='%s', name='%s', type=%s, host='%s', port=%d, database='%s', user='%s'}"
            .formatted(id, name, type, host, port, database, username);
    }

    // ── Private Helpers ─────────────────────────────────────────────────────

    private static String requireNonBlank(String value, String fieldName) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Field '" + fieldName + "' must not be null or blank");
        }
        return value.trim();
    }
}
