package com.dis.config.model;

import com.dis.common.enums.DatabaseType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * A credential-free summary of a {@link com.dis.common.model.ConnectionProfile},
 * safe for serialising in API responses and listing in the UI connection picker.
 *
 * <p>Passwords, encrypted values, and extra driver properties are deliberately
 * excluded so this record can be freely transmitted over HTTP without risk
 * of credential exposure.
 *
 * @param id         Unique profile identifier (matches {@code ConnectionProfile#id()}).
 * @param name       Human-readable display name.
 * @param type       Target database engine.
 * @param host       Database server hostname.
 * @param port       TCP port.
 * @param database   Database / service name.
 * @param schemaName Default schema name; {@code null} if not specified.
 * @param sourceFile Name of the YAML file this profile was loaded from.
 *
 * @since 1.0.0
 */
public record ConnectionProfileSummary(

    @NotBlank String id,
    @NotBlank String name,
    @NotNull  DatabaseType type,
    @NotBlank String host,
    int           port,
    @NotBlank String database,
    String        schemaName,    // nullable
    @NotBlank String sourceFile

) {

    /**
     * Creates a {@code ConnectionProfileSummary} from a full
     * {@link com.dis.common.model.ConnectionProfile}.
     *
     * @param profile the full profile (credentials are stripped)
     * @return credential-free summary
     */
    public static ConnectionProfileSummary from(com.dis.common.model.ConnectionProfile profile) {
        return new ConnectionProfileSummary(
            profile.id(),
            profile.name(),
            profile.type(),
            profile.host(),
            profile.port(),
            profile.database(),
            profile.schemaName(),
            profile.sourceFile()
        );
    }

    /**
     * Returns a concise display string suitable for log messages or list items.
     *
     * @return display string in the format {@code "name (type @ host:port/database)"}
     */
    public String displayLabel() {
        return "%s (%s @ %s:%d/%s)".formatted(name, type.name(), host, port, database);
    }
}
