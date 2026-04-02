package com.dis.common.enums;

import com.dis.common.exception.UnknownDatabaseTypeException;

/**
 * Enumeration of all supported target database engines.
 *
 * <p>Each constant carries the JDBC driver class name, a URL template
 * (using {@code %s} placeholders for host, port, and database), and
 * the vendor-standard default port.  This keeps all JDBC wiring in one
 * place so adapter implementations never hard-code driver strings.
 *
 * <p>URL template placeholders (in order):
 * <ol>
 *   <li>host</li>
 *   <li>port</li>
 *   <li>database / service name</li>
 * </ol>
 *
 * <p>Example usage:
 * <pre>{@code
 * DatabaseType type = DatabaseType.fromString("postgresql");
 * String url = String.format(type.getUrlTemplate(), host, port, db);
 * }</pre>
 *
 * @since 1.0.0
 */
public enum DatabaseType {

    /**
     * Oracle Database — thin JDBC driver.
     * Supports both service-name ({@code @//host:port/service}) and
     * legacy SID ({@code @host:port:sid}) formats; the template uses
     * the modern service-name style.
     */
    ORACLE(
        "oracle.jdbc.OracleDriver",
        "jdbc:oracle:thin:@//%s:%d/%s",
        1521
    ),

    /**
     * PostgreSQL — official pgjdbc driver.
     */
    POSTGRESQL(
        "org.postgresql.Driver",
        "jdbc:postgresql://%s:%d/%s",
        5432
    ),

    /**
     * Microsoft SQL Server — Microsoft JDBC driver (mssql-jdbc).
     * Encryption is appended by the adapter layer per profile settings.
     */
    MSSQL(
        "com.microsoft.sqlserver.jdbc.SQLServerDriver",
        "jdbc:sqlserver://%s:%d;databaseName=%s",
        1433
    );

    // ── Fields ─────────────────────────────────────────────────────────────

    /** Fully-qualified JDBC driver class name, used for {@code Class.forName()} registration. */
    private final String driverClass;

    /**
     * {@link String#format}-compatible JDBC URL template.
     * Placeholders: {@code %s} host, {@code %d} port, {@code %s} database/service.
     */
    private final String urlTemplate;

    /** Vendor-recommended default TCP port. */
    private final int defaultPort;

    // ── Constructor ─────────────────────────────────────────────────────────

    DatabaseType(String driverClass, String urlTemplate, int defaultPort) {
        this.driverClass  = driverClass;
        this.urlTemplate  = urlTemplate;
        this.defaultPort  = defaultPort;
    }

    // ── Accessors ───────────────────────────────────────────────────────────

    /**
     * Returns the fully-qualified JDBC driver class name.
     *
     * @return JDBC driver class, never {@code null}
     */
    public String getDriverClass() { return driverClass; }

    /**
     * Returns the JDBC URL {@link String#format} template.
     * Use {@code String.format(type.getUrlTemplate(), host, port, database)}.
     *
     * @return URL template with three positional placeholders
     */
    public String getUrlTemplate() { return urlTemplate; }

    /**
     * Returns the vendor-standard default TCP port for this database engine.
     *
     * @return default port number
     */
    public int getDefaultPort() { return defaultPort; }

    // ── Factory ─────────────────────────────────────────────────────────────

    /**
     * Looks up a {@code DatabaseType} by a case-insensitive string value.
     *
     * <p>Accepted aliases (case-insensitive):
     * <ul>
     *   <li>{@code "oracle"}, {@code "ORACLE"}</li>
     *   <li>{@code "postgresql"}, {@code "postgres"}, {@code "pg"}</li>
     *   <li>{@code "mssql"}, {@code "sqlserver"}, {@code "sql_server"}</li>
     * </ul>
     *
     * @param value string identifier from YAML / user input
     * @return matching {@code DatabaseType}
     * @throws UnknownDatabaseTypeException if no match is found
     * @throws IllegalArgumentException     if {@code value} is {@code null} or blank
     */
    public static DatabaseType fromString(String value) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("DatabaseType string must not be null or blank");
        }
        return switch (value.trim().toLowerCase()) {
            case "oracle"                    -> ORACLE;
            case "postgresql", "postgres", "pg" -> POSTGRESQL;
            case "mssql", "sqlserver", "sql_server", "mssqlserver" -> MSSQL;
            default -> throw new UnknownDatabaseTypeException(
                "Unsupported database type: '" + value + "'. Supported: oracle, postgresql, mssql");
        };
    }

    /**
     * Builds a ready-to-use JDBC URL from connection parameters.
     *
     * @param host     database server hostname or IP
     * @param port     TCP port (use {@link #getDefaultPort()} if unknown)
     * @param database database name or Oracle service name
     * @return formatted JDBC URL string
     */
    public String buildJdbcUrl(String host, int port, String database) {
        return String.format(urlTemplate, host, port, database);
    }
}
