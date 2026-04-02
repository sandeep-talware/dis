package com.dis.adapter.model;

import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Immutable snapshot of database-level metadata returned by
 * {@link com.dis.adapter.api.DatabaseAdapter#getMetadata()}.
 *
 * <p>Populated using JDBC {@link java.sql.DatabaseMetaData} and supplementary
 * catalogue queries.  Used by the UI connection panel and AI schema context builder.
 *
 * @param productName      Database product name (e.g. {@code "Oracle"}, {@code "PostgreSQL"}).
 * @param productVersion   Full version string reported by the DBMS.
 * @param driverName       JDBC driver name (e.g. {@code "Oracle JDBC driver"}).
 * @param driverVersion    JDBC driver version string.
 * @param defaultSchema    Default schema/owner for the authenticated user.
 * @param availableSchemas All schemas visible to the connected user; sorted alphabetically.
 * @param properties       Additional engine-specific properties (e.g. max connections,
 *                         character set).  Never {@code null}; may be empty.
 *
 * @since 1.0.0
 */
public record DatabaseMetadataResult(
    String              productName,
    String              productVersion,
    String              driverName,
    String              driverVersion,
    String              defaultSchema,
    List<String>        availableSchemas,
    Map<String, String> properties
) {
    /** Compact constructor — wraps collections as unmodifiable. */
    public DatabaseMetadataResult {
        availableSchemas = (availableSchemas != null)
            ? Collections.unmodifiableList(availableSchemas)
            : Collections.emptyList();
        properties = (properties != null)
            ? Collections.unmodifiableMap(properties)
            : Collections.emptyMap();
    }
}
