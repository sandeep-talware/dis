package com.dis.adapter.core;

import com.dis.adapter.api.DatabaseAdapter;
import com.dis.adapter.model.DatabaseMetadataResult;
import com.dis.adapter.util.ResultSetMapper;
import com.dis.adapter.util.SqlDialectHelper;
import com.dis.common.enums.DatabaseType;
import com.dis.common.exception.ConfigurationException;
import com.dis.common.exception.QueryExecutionException;
import com.dis.common.model.ColumnAttribute;
import com.dis.common.model.ConnectionProfile;
import com.dis.common.model.QueryResult;
import com.dis.common.model.Relation;
import com.dis.common.model.SchemaObject;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import javax.sql.DataSource;
import java.sql.*;
import java.util.*;

/**
 * Abstract base class implementing the <strong>Template Method</strong> pattern
 * for all JDBC-based database adapters.
 *
 * <h2>Responsibilities</h2>
 * <ul>
 *   <li>HikariCP pool creation and lifecycle management.</li>
 *   <li>Common {@link #executeQuery} and {@link #executeUpdate} implementations
 *       with: parameter binding, query timeout, result mapping, JSON column
 *       detection, and execution time tracking.</li>
 *   <li>Retry logic (3 attempts, exponential back-off) for transient failures.</li>
 *   <li>Centralised exception mapping to {@link QueryExecutionException}.</li>
 * </ul>
 *
 * <h2>Template methods (must be implemented by subclasses)</h2>
 * <ul>
 *   <li>{@link #buildJdbcUrl(ConnectionProfile)} — constructs the JDBC URL.</li>
 *   <li>{@link #getObjectsQuery(String)} — SQL to list schema objects.</li>
 *   <li>{@link #getAttributesQuery(String, String)} — SQL to describe columns.</li>
 *   <li>{@link #getRelationsQuery(String, String)} — SQL to list FK/PK/UK relations.</li>
 *   <li>{@link #getValuesQuery(String, String, String)} — SQL to get distinct values.</li>
 *   <li>{@link #mapToSchemaObject(Map)} — converts a row map to {@link SchemaObject}.</li>
 *   <li>{@link #mapToColumnAttribute(Map)} — converts a row map to {@link ColumnAttribute}.</li>
 *   <li>{@link #mapToRelation(Map)} — converts a row map to {@link Relation}.</li>
 * </ul>
 *
 * @since 1.0.0
 */
public abstract class AbstractJdbcAdapter implements DatabaseAdapter {

    protected final Logger log = LoggerFactory.getLogger(getClass());

    // ── Configuration ─────────────────────────────────────────────────────────
    protected final ConnectionProfile profile;
    private final int queryTimeoutSeconds;

    // ── Retry ─────────────────────────────────────────────────────────────────
    private static final int    MAX_RETRIES         = 3;
    private static final long   RETRY_BASE_DELAY_MS = 500L;

    // ── Infrastructure ────────────────────────────────────────────────────────
    private volatile HikariDataSource dataSource;
    private volatile NamedParameterJdbcTemplate jdbcTemplate;
    private final Object poolLock = new Object();

    // ── Constructor ───────────────────────────────────────────────────────────

    /**
     * Constructs the adapter and lazily initialises the HikariCP pool
     * (pool is created on first query, not at construction time).
     *
     * @param profile              connection profile (credentials already decrypted)
     * @param queryTimeoutSeconds  JDBC statement timeout; 0 = driver default
     */
    protected AbstractJdbcAdapter(ConnectionProfile profile, int queryTimeoutSeconds) {
        this.profile              = Objects.requireNonNull(profile, "profile must not be null");
        this.queryTimeoutSeconds  = queryTimeoutSeconds;
    }

    /**
     * Constructor that accepts a pre-built {@link DataSource} — used in unit tests
     * to inject a test datasource (e.g. H2 in-memory) without starting HikariCP.
     *
     * @param profile   connection profile
     * @param dataSource externally provided datasource
     * @param queryTimeoutSeconds JDBC statement timeout
     */
    protected AbstractJdbcAdapter(ConnectionProfile profile, DataSource dataSource, int queryTimeoutSeconds) {
        this.profile             = Objects.requireNonNull(profile);
        this.dataSource          = dataSource instanceof HikariDataSource hds ? hds : null;
        this.jdbcTemplate        = new NamedParameterJdbcTemplate(dataSource);
        this.queryTimeoutSeconds = queryTimeoutSeconds;
    }

    // ── Template Methods (must be implemented by subclasses) ─────────────────

    /**
     * Returns the JDBC URL for this adapter's connection profile.
     *
     * @param p the connection profile
     * @return complete JDBC URL string
     */
    protected abstract String buildJdbcUrl(ConnectionProfile p);

    /**
     * Returns the SQL query that lists schema objects (tables, views, etc.)
     * for the given schema.
     *
     * @param schema schema/owner name; may be used as a bind parameter
     * @return parameterised SQL; use {@code :schema} as the named parameter
     */
    protected abstract String getObjectsQuery(String schema);

    /**
     * Returns the SQL query that retrieves column metadata for a table/view.
     *
     * @param schema     schema/owner name
     * @param objectName table or view name
     * @return parameterised SQL
     */
    protected abstract String getAttributesQuery(String schema, String objectName);

    /**
     * Returns the SQL query that retrieves referential-integrity relations for a table.
     *
     * @param schema     schema/owner name
     * @param objectName table name
     * @return parameterised SQL
     */
    protected abstract String getRelationsQuery(String schema, String objectName);

    /**
     * Returns the SQL query that retrieves distinct values for a column.
     *
     * @param schema schema/owner name
     * @param table  table name
     * @param column column name
     * @return parameterised SQL with a LIMIT/TOP/ROWNUM clause applied
     */
    protected abstract String getValuesQuery(String schema, String table, String column);

    /** Converts a raw result-set row to a {@link SchemaObject}. */
    protected abstract SchemaObject mapToSchemaObject(Map<String, Object> row);

    /** Converts a raw result-set row to a {@link ColumnAttribute}. */
    protected abstract ColumnAttribute mapToColumnAttribute(Map<String, Object> row);

    /** Converts a raw result-set row to a {@link Relation}. */
    protected abstract Relation mapToRelation(Map<String, Object> row);

    // ── DatabaseAdapter Implementation ────────────────────────────────────────

    /** {@inheritDoc} */
    @Override
    public List<SchemaObject> getObjects(String schema) {
        String sql = getObjectsQuery(schema);
        Map<String, Object> params = schema != null
            ? Map.of("schema", schema.toUpperCase())
            : Map.of();
        return executeWithRetry(() -> {
            List<Map<String, Object>> rows = queryForRows(sql, params);
            return rows.stream().map(this::mapToSchemaObject).toList();
        }, "getObjects");
    }

    /** {@inheritDoc} */
    @Override
    public List<ColumnAttribute> getAttributes(String schema, String objectName) {
        String sql = getAttributesQuery(schema, objectName);
        Map<String, Object> params = Map.of(
            "schema",     schema != null     ? schema.toUpperCase()     : "",
            "objectName", objectName != null ? objectName.toUpperCase() : ""
        );
        return executeWithRetry(() -> {
            List<Map<String, Object>> rows = queryForRows(sql, params);
            return rows.stream().map(this::mapToColumnAttribute).toList();
        }, "getAttributes");
    }

    /** {@inheritDoc} */
    @Override
    public List<Relation> getRelations(String schema, String objectName) {
        String sql = getRelationsQuery(schema, objectName);
        Map<String, Object> params = Map.of(
            "schema",     schema != null     ? schema.toUpperCase()     : "",
            "objectName", objectName != null ? objectName.toUpperCase() : ""
        );
        return executeWithRetry(() -> {
            List<Map<String, Object>> rows = queryForRows(sql, params);
            return rows.stream().map(this::mapToRelation).toList();
        }, "getRelations");
    }

    /** {@inheritDoc} */
    @Override
    public List<Object> getValues(String schema, String table, String column, int limit) {
        String sql = SqlDialectHelper.applyLimit(
            getValuesQuery(schema, table, column), limit, getDatabaseType());
        Map<String, Object> params = Map.of(
            "schema", schema != null ? schema.toUpperCase() : "",
            "table",  table  != null ? table.toUpperCase()  : "",
            "column", column != null ? column               : ""
        );
        return executeWithRetry(() -> {
            List<Map<String, Object>> rows = queryForRows(sql, params);
            return rows.stream()
                .map(row -> row.values().iterator().next())
                .toList();
        }, "getValues");
    }

    /** {@inheritDoc} */
    @Override
    public QueryResult executeQuery(String sql, Map<String, Object> params) {
        long start = System.currentTimeMillis();
        return executeWithRetry(() -> {
            List<Map<String, Object>> rows = queryForRows(sql, params != null ? params : Map.of());
            long elapsed = System.currentTimeMillis() - start;
            List<String> columns = rows.isEmpty() ? List.of() : new ArrayList<>(rows.get(0).keySet());
            return QueryResult.success(
                UUID.randomUUID().toString(),
                getDatabaseType().name(),
                columns, rows, sql, null, elapsed
            );
        }, "executeQuery");
    }

    /** {@inheritDoc} */
    @Override
    public int executeUpdate(String sql) {
        return executeWithRetry(() -> {
            log.debug("executeUpdate on {}: {}", profile.id(), sql);
            return getJdbcTemplate().getJdbcTemplate().update(sql);
        }, "executeUpdate");
    }

    /** {@inheritDoc} */
    @Override
    public boolean testConnection() {
        try {
            String heartbeat = SqlDialectHelper.heartbeatQuery(getDatabaseType());
            getJdbcTemplate().getJdbcTemplate().execute(heartbeat);
            log.debug("Connection test OK for profile: {}", profile.id());
            return true;
        } catch (Exception e) {
            log.warn("Connection test FAILED for profile '{}': {}", profile.id(), e.getMessage());
            return false;
        }
    }

    /** {@inheritDoc} */
    @Override
    public DatabaseMetadataResult getMetadata() {
        return executeWithRetry(() -> {
            try (Connection conn = getDataSource().getConnection()) {
                DatabaseMetaData meta = conn.getMetaData();
                List<String> schemas = new ArrayList<>();
                try (ResultSet rs = meta.getSchemas()) {
                    while (rs.next()) schemas.add(rs.getString("TABLE_SCHEM"));
                }
                return new DatabaseMetadataResult(
                    meta.getDatabaseProductName(),
                    meta.getDatabaseProductVersion(),
                    meta.getDriverName(),
                    meta.getDriverVersion(),
                    conn.getSchema(),
                    schemas,
                    Map.of(
                        "maxConnections",  String.valueOf(meta.getMaxConnections()),
                        "readOnly",        String.valueOf(conn.isReadOnly()),
                        "autoCommit",      String.valueOf(conn.getAutoCommit())
                    )
                );
            }
        }, "getMetadata");
    }

    /** {@inheritDoc} */
    @Override
    public void close() {
        synchronized (poolLock) {
            if (dataSource != null && !dataSource.isClosed()) {
                dataSource.close();
                log.info("HikariCP pool closed for profile: {}", profile.id());
            }
            dataSource    = null;
            jdbcTemplate  = null;
        }
    }

    // ── HikariCP Pool Management ──────────────────────────────────────────────

    /**
     * Returns the lazily-initialised HikariCP {@link DataSource}.
     * Creates the pool on first call (double-checked locking).
     */
    protected DataSource getDataSource() {
        if (dataSource == null || dataSource.isClosed()) {
            synchronized (poolLock) {
                if (dataSource == null || dataSource.isClosed()) {
                    dataSource   = createPool();
                    jdbcTemplate = new NamedParameterJdbcTemplate(dataSource);
                }
            }
        }
        return dataSource;
    }

    /** Returns the lazily-initialised {@link NamedParameterJdbcTemplate}. */
    protected NamedParameterJdbcTemplate getJdbcTemplate() {
        getDataSource(); // ensures both dataSource and jdbcTemplate are initialised
        return jdbcTemplate;
    }

    /**
     * Creates the HikariCP pool from the connection profile.
     * Passwords are never logged.
     */
    private HikariDataSource createPool() {
        log.info("Creating HikariCP pool for profile '{}' ({}@{}:{})",
            profile.id(), profile.username(), profile.host(), profile.port());

        HikariConfig cfg = new HikariConfig();
        cfg.setJdbcUrl(buildJdbcUrl(profile));
        cfg.setUsername(profile.username());
        cfg.setPassword(profile.encryptedPassword()); // already decrypted by loader
        cfg.setDriverClassName(profile.type().getDriverClass());
        cfg.setPoolName("DIS-" + profile.id());

        // Pool sizing from profile extra properties (or sensible defaults)
        cfg.setMaximumPoolSize(intProp("maximumPoolSize", 10));
        cfg.setMinimumIdle(intProp("minimumIdle", 2));
        cfg.setConnectionTimeout(longProp("connectionTimeoutMs", 30_000L));
        cfg.setIdleTimeout(longProp("idleTimeoutMs", 600_000L));
        cfg.setMaxLifetime(longProp("maxLifetimeMs", 1_800_000L));

        // Statement timeout via connection init SQL (per-driver)
        if (queryTimeoutSeconds > 0) {
            applyQueryTimeout(cfg, queryTimeoutSeconds);
        }

        // Apply any extra driver-level properties from the profile
        if (profile.extraProperties() != null) {
            profile.extraProperties().forEach(cfg::addDataSourceProperty);
        }

        try {
            return new HikariDataSource(cfg);
        } catch (Exception e) {
            throw new ConfigurationException(
                "Failed to create HikariCP pool for profile '" + profile.id() + "': " + e.getMessage(), e);
        }
    }

    /**
     * Applies the query timeout as a connection-init property.
     * Each database requires a different mechanism.
     */
    protected void applyQueryTimeout(HikariConfig cfg, int timeoutSeconds) {
        // Default: no-op; subclasses override for engine-specific init SQL
    }

    // ── Retry Logic ───────────────────────────────────────────────────────────

    /**
     * Executes a query operation with up to {@value #MAX_RETRIES} retry attempts
     * using exponential back-off (500ms → 1000ms → 2000ms).
     *
     * <p>Only transient connection errors trigger a retry.
     * {@link QueryExecutionException} caused by invalid SQL is re-thrown immediately
     * without retrying.
     *
     * @param operation   the query lambda to execute
     * @param operationId human-readable name for logging
     * @param <T>         return type
     * @return the operation result
     */
    protected <T> T executeWithRetry(QueryOperation<T> operation, String operationId) {
        Exception lastException = null;
        for (int attempt = 1; attempt <= MAX_RETRIES; attempt++) {
            try {
                return operation.execute();
            } catch (QueryExecutionException e) {
                // SQL errors (syntax, constraint) — don't retry
                throw e;
            } catch (Exception e) {
                lastException = e;
                boolean isTransient = isTransientException(e);
                log.warn("{} attempt {}/{} failed for '{}': {} (transient={})",
                    operationId, attempt, MAX_RETRIES, profile.id(), e.getMessage(), isTransient);

                if (!isTransient || attempt == MAX_RETRIES) break;

                long delay = RETRY_BASE_DELAY_MS * (1L << (attempt - 1)); // 500, 1000, 2000
                try { Thread.sleep(delay); }
                catch (InterruptedException ie) { Thread.currentThread().interrupt(); break; }
            }
        }
        throw new QueryExecutionException(
            operationId + " failed after " + MAX_RETRIES + " attempts for profile '"
            + profile.id() + "': " + (lastException != null ? lastException.getMessage() : "unknown"),
            null, lastException
        );
    }

    /**
     * Returns {@code true} if the exception is a transient connection error
     * that warrants a retry.
     */
    private boolean isTransientException(Exception e) {
        if (e instanceof java.sql.SQLTransientConnectionException) return true;
        if (e instanceof java.sql.SQLRecoverableException)         return true;
        String msg = e.getMessage();
        if (msg == null) return false;
        String lower = msg.toLowerCase();
        return lower.contains("connection")
            || lower.contains("timeout")
            || lower.contains("reset")
            || lower.contains("closed")
            || lower.contains("broken pipe");
    }

    // ── Common Query Execution ────────────────────────────────────────────────

    /**
     * Executes a named-parameter SQL query and maps the ResultSet to a list of row maps.
     * Applies the configured statement timeout.
     */
    protected List<Map<String, Object>> queryForRows(String sql, Map<String, Object> params) {
        log.debug("queryForRows [{}]: {}", profile.id(), sql);
        try {
            int timeout = queryTimeoutSeconds;
            return getJdbcTemplate().execute(sql,
                new MapSqlParameterSource(params != null ? params : Map.of()),
                ps -> {
                    if (timeout > 0) ps.setQueryTimeout(timeout);
                    try (ResultSet rs = ps.executeQuery()) {
                        return ResultSetMapper.mapAll(rs);
                    }
                }
            );
        } catch (QueryExecutionException e) {
            throw e;
        } catch (Exception e) {
            throw new QueryExecutionException(
                "Query failed on '" + profile.id() + "': " + e.getMessage(), sql, e);
        }
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private int intProp(String key, int defaultValue) {
        if (profile.extraProperties() == null) return defaultValue;
        String val = profile.extraProperties().get(key);
        if (val == null) return defaultValue;
        try { return Integer.parseInt(val.trim()); }
        catch (NumberFormatException e) { return defaultValue; }
    }

    private long longProp(String key, long defaultValue) {
        if (profile.extraProperties() == null) return defaultValue;
        String val = profile.extraProperties().get(key);
        if (val == null) return defaultValue;
        try { return Long.parseLong(val.trim()); }
        catch (NumberFormatException e) { return defaultValue; }
    }

    /** Functional interface for retryable query operations. */
    @FunctionalInterface
    protected interface QueryOperation<T> {
        T execute() throws Exception;
    }
}
