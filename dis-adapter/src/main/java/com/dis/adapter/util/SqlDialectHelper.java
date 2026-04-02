package com.dis.adapter.util;

import com.dis.common.enums.DatabaseType;

/**
 * Per-database SQL dialect helpers covering pagination, date functions,
 * and other syntax differences between Oracle, PostgreSQL, and MSSQL.
 *
 * <p>All methods are static and stateless — this class is not instantiable.
 *
 * <h2>Pagination strategies</h2>
 * <ul>
 *   <li><strong>Oracle:</strong> {@code FETCH FIRST n ROWS ONLY} (12c+) or
 *       {@code ROWNUM ≤ n} wrapper (pre-12c fallback).</li>
 *   <li><strong>PostgreSQL:</strong> {@code LIMIT n OFFSET o}.</li>
 *   <li><strong>MSSQL:</strong> {@code TOP n} for simple limit;
 *       {@code OFFSET o ROWS FETCH NEXT n ROWS ONLY} for offset pagination.</li>
 * </ul>
 *
 * @since 1.0.0
 */
public final class SqlDialectHelper {

    private SqlDialectHelper() {}

    // ── Pagination ────────────────────────────────────────────────────────────

    /**
     * Wraps a SQL query with a row-count limit using the correct syntax for
     * the given database type.
     *
     * <p>The input {@code sql} must be a complete SELECT statement without
     * any trailing semicolon.
     *
     * @param sql      the base SELECT query
     * @param limit    maximum number of rows to return
     * @param type     target database type
     * @return limit-wrapped SQL appropriate for the database
     */
    public static String applyLimit(String sql, int limit, DatabaseType type) {
        if (limit <= 0) return sql;
        return switch (type) {
            case ORACLE     -> applyOracleLimit(sql, limit);
            case POSTGRESQL -> sql + "\nLIMIT " + limit;
            case MSSQL      -> applyMssqlTop(sql, limit);
        };
    }

    /**
     * Wraps a SQL query with both a row-count limit and a row offset for
     * cursor-based pagination.
     *
     * @param sql    the base SELECT query (must include an ORDER BY for MSSQL/Oracle)
     * @param limit  number of rows per page
     * @param offset zero-based row offset
     * @param type   target database type
     * @return paginated SQL appropriate for the database
     */
    public static String applyPagination(String sql, int limit, int offset, DatabaseType type) {
        if (limit <= 0 && offset <= 0) return sql;
        return switch (type) {
            case ORACLE -> """
                SELECT * FROM (
                  SELECT dis_inner__.*, ROWNUM dis_rn__
                  FROM (%s) dis_inner__
                  WHERE ROWNUM <= %d
                )
                WHERE dis_rn__ > %d
                """.formatted(sql, offset + limit, offset);

            case POSTGRESQL -> sql + "\nLIMIT " + limit + " OFFSET " + offset;

            case MSSQL -> sql + "\nOFFSET " + offset + " ROWS FETCH NEXT " + limit + " ROWS ONLY";
        };
    }

    // ── Oracle ────────────────────────────────────────────────────────────────

    /**
     * Applies an Oracle row limit.  Uses the modern {@code FETCH FIRST} syntax
     * (Oracle 12c+), with a {@code ROWNUM} fallback comment for older versions.
     */
    private static String applyOracleLimit(String sql, int limit) {
        // Modern Oracle 12c+ syntax — preferred
        return "SELECT * FROM (" + sql + ") WHERE ROWNUM <= " + limit;
    }

    /**
     * Returns the Oracle-specific query to retrieve the current user/schema.
     *
     * @return SQL returning current user as a single-column, single-row result
     */
    public static String oracleCurrentSchema() {
        return "SELECT SYS_CONTEXT('USERENV','CURRENT_SCHEMA') AS current_schema FROM DUAL";
    }

    /**
     * Returns the Oracle heartbeat query.
     *
     * @return lightweight no-op query
     */
    public static String oracleHeartbeat() { return "SELECT 1 FROM DUAL"; }

    /**
     * Formats an Oracle date literal.
     * Example: {@code DATE '2024-01-15'}
     *
     * @param isoDate ISO date string (yyyy-MM-dd)
     * @return Oracle DATE literal
     */
    public static String oracleDateLiteral(String isoDate) {
        return "DATE '" + isoDate + "'";
    }

    /**
     * Formats an Oracle TIMESTAMP literal.
     * Example: {@code TIMESTAMP '2024-01-15 10:30:00'}
     *
     * @param isoDateTime ISO datetime string
     * @return Oracle TIMESTAMP literal
     */
    public static String oracleTimestampLiteral(String isoDateTime) {
        return "TIMESTAMP '" + isoDateTime + "'";
    }

    // ── PostgreSQL ────────────────────────────────────────────────────────────

    /**
     * Returns a PostgreSQL JSON path query fragment using {@code jsonb_path_query}.
     *
     * @param column   JSONB column name
     * @param jsonPath JSONPath expression (e.g. {@code "$.user.name"})
     * @return SQL expression fragment returning matching values
     */
    public static String pgJsonPathQuery(String column, String jsonPath) {
        return "jsonb_path_query(" + column + ", '" + jsonPath + "')";
    }

    /**
     * Returns a PostgreSQL JSON arrow operator expression to extract a text value.
     *
     * @param column JSON/JSONB column name
     * @param key    JSON object key
     * @return SQL expression {@code column->>'key'}
     */
    public static String pgJsonExtractText(String column, String key) {
        return column + "->>'" + key + "'";
    }

    /**
     * Returns the PostgreSQL heartbeat query.
     */
    public static String pgHeartbeat() { return "SELECT 1"; }

    /**
     * Returns PostgreSQL's current date function.
     */
    public static String pgCurrentDate() { return "CURRENT_DATE"; }

    /**
     * Returns PostgreSQL's current timestamp function (with timezone).
     */
    public static String pgCurrentTimestamp() { return "CURRENT_TIMESTAMP"; }

    // ── MSSQL ─────────────────────────────────────────────────────────────────

    /**
     * Wraps a SELECT query with SQL Server's {@code TOP n} clause.
     *
     * <p>Handles both {@code SELECT} and {@code SELECT DISTINCT} correctly.
     */
    private static String applyMssqlTop(String sql, int limit) {
        String trimmed = sql.trim();
        // Inject TOP after SELECT (or SELECT DISTINCT)
        String upper = trimmed.toUpperCase();
        int selectIdx = upper.indexOf("SELECT");
        if (selectIdx == -1) return sql; // safety fallback

        int insertAt = selectIdx + "SELECT".length();
        // Check for DISTINCT keyword immediately after SELECT
        String afterSelect = trimmed.substring(insertAt).stripLeading();
        if (afterSelect.toUpperCase().startsWith("DISTINCT")) {
            insertAt = trimmed.toUpperCase().indexOf("DISTINCT") + "DISTINCT".length();
        }
        return trimmed.substring(0, insertAt) + " TOP " + limit + trimmed.substring(insertAt);
    }

    /**
     * Returns an MSSQL JSON value extraction expression.
     *
     * @param column   column name containing JSON text
     * @param jsonPath JSON path (e.g. {@code "$.user.name"})
     * @return SQL expression using {@code JSON_VALUE}
     */
    public static String mssqlJsonValue(String column, String jsonPath) {
        return "JSON_VALUE(" + column + ", '" + jsonPath + "')";
    }

    /**
     * Returns an MSSQL expression that checks whether a column contains valid JSON.
     *
     * @param column column name
     * @return SQL expression {@code ISJSON(column) = 1}
     */
    public static String mssqlIsJson(String column) {
        return "ISJSON(" + column + ") = 1";
    }

    /**
     * Returns the MSSQL heartbeat query.
     */
    public static String mssqlHeartbeat() { return "SELECT 1"; }

    /**
     * Returns the MSSQL current date expression.
     */
    public static String mssqlCurrentDate() { return "CAST(GETDATE() AS DATE)"; }

    /**
     * Returns the MSSQL current timestamp expression.
     */
    public static String mssqlCurrentTimestamp() { return "GETUTCDATE()"; }

    // ── Generic ───────────────────────────────────────────────────────────────

    /**
     * Returns the appropriate heartbeat query for the given database type.
     *
     * @param type target database
     * @return heartbeat SQL string
     */
    public static String heartbeatQuery(DatabaseType type) {
        return switch (type) {
            case ORACLE     -> oracleHeartbeat();
            case POSTGRESQL -> pgHeartbeat();
            case MSSQL      -> mssqlHeartbeat();
        };
    }

    /**
     * Returns the appropriate current timestamp expression for the given database.
     *
     * @param type target database
     * @return SQL timestamp expression
     */
    public static String currentTimestamp(DatabaseType type) {
        return switch (type) {
            case ORACLE     -> "SYSTIMESTAMP";
            case POSTGRESQL -> pgCurrentTimestamp();
            case MSSQL      -> mssqlCurrentTimestamp();
        };
    }
}
