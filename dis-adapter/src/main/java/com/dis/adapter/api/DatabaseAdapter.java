package com.dis.adapter.api;

import com.dis.common.enums.DatabaseType;
import com.dis.common.model.ColumnAttribute;
import com.dis.common.model.QueryResult;
import com.dis.common.model.Relation;
import com.dis.common.model.SchemaObject;
import com.dis.adapter.model.DatabaseMetadataResult;

import java.util.List;
import java.util.Map;

/**
 * Strategy interface — the single contract all database adapter implementations
 * must fulfil.
 *
 * <h2>Design rationale</h2>
 * <p>Each method maps directly to one of the DIS tool operations so the tool
 * layer can delegate to any adapter without knowing the underlying engine.
 * Adding a new database engine requires only a new implementation of this
 * interface — no changes to any other module (Open/Closed Principle).
 *
 * <h2>Thread safety</h2>
 * <p>Implementations back each adapter instance with a HikariCP pool and must
 * be safe for concurrent calls from multiple request threads.
 *
 * <h2>Resource management</h2>
 * <p>Adapters are long-lived Spring beans (or cached objects).  Call
 * {@link #close()} only when the profile is permanently removed.
 * Normal query failures must not close the underlying pool.
 *
 * @since 1.0.0
 */
public interface DatabaseAdapter extends AutoCloseable {

    // ── Schema Inspection ────────────────────────────────────────────────────

    /**
     * Returns all schema objects (tables, views, indexes, sequences) visible
     * to the connected user within the specified schema.
     *
     * @param schema schema/owner name; {@code null} uses the connection's default schema
     * @return unmodifiable list of schema objects, sorted by object type then name
     * @throws com.dis.common.exception.QueryExecutionException on query failure
     */
    List<SchemaObject> getObjects(String schema);

    /**
     * Returns column-level attribute metadata for a specific table or view.
     *
     * @param schema     schema/owner containing the object
     * @param objectName table or view name
     * @return ordered list of column attributes (by ordinal position)
     * @throws com.dis.common.exception.QueryExecutionException on query failure
     */
    List<ColumnAttribute> getAttributes(String schema, String objectName);

    /**
     * Returns all referential-integrity relationships (FK, PK, UK) for a table.
     *
     * @param schema     schema/owner containing the object
     * @param objectName table name
     * @return list of relations; empty list if none defined
     * @throws com.dis.common.exception.QueryExecutionException on query failure
     */
    List<Relation> getRelations(String schema, String objectName);

    /**
     * Returns distinct values of a specific column — useful for filter
     * suggestions and AI context enrichment.
     *
     * @param schema schema/owner name
     * @param table  table name
     * @param column column name
     * @param limit  maximum number of distinct values to return
     * @return list of distinct values (may include {@code null})
     * @throws com.dis.common.exception.QueryExecutionException on query failure
     */
    List<Object> getValues(String schema, String table, String column, int limit);

    // ── Query Execution ───────────────────────────────────────────────────────

    /**
     * Executes a parameterised SQL SELECT and returns a structured result.
     *
     * <p>JSON columns are automatically detected and parsed into nested maps.
     * Execution is subject to the configured query timeout.
     *
     * @param sql    SQL SELECT statement; may contain named ({@code :param}) or
     *               positional ({@code ?}) placeholders
     * @param params parameter bindings (may be empty or {@code null})
     * @return structured query result with columns, rows, and execution metadata
     * @throws com.dis.common.exception.QueryExecutionException on query or timeout failure
     */
    QueryResult executeQuery(String sql, Map<String, Object> params);

    /**
     * Executes a SQL DML statement (INSERT, UPDATE, DELETE) and returns the
     * number of rows affected.
     *
     * @param sql SQL DML statement (no placeholders — caller must pre-sanitise)
     * @return number of rows affected
     * @throws com.dis.common.exception.QueryExecutionException on failure
     */
    int executeUpdate(String sql);

    // ── Metadata ──────────────────────────────────────────────────────────────

    /**
     * Returns database-level metadata: product name, version, driver info,
     * and available schemas.
     *
     * @return populated {@link DatabaseMetadataResult}
     * @throws com.dis.common.exception.QueryExecutionException on failure
     */
    DatabaseMetadataResult getMetadata();

    // ── Lifecycle ─────────────────────────────────────────────────────────────

    /**
     * Tests the connection by executing a lightweight heartbeat query.
     *
     * @return {@code true} if the connection is healthy
     */
    boolean testConnection();

    /**
     * Returns the database engine type this adapter targets.
     *
     * @return non-null {@link DatabaseType}
     */
    DatabaseType getDatabaseType();

    /**
     * Closes the underlying HikariCP pool and releases all resources.
     * <strong>Call only when the connection profile is permanently removed.</strong>
     * Normal query failures must not trigger this method.
     */
    @Override
    void close();
}
