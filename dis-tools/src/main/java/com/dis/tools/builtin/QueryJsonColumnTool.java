package com.dis.tools.builtin;

import com.dis.adapter.util.SqlDialectHelper;
import com.dis.common.enums.DatabaseType;
import com.dis.common.model.QueryResult;
import com.dis.common.util.JsonUtils;
import com.dis.tools.api.*;
import com.dis.tools.exception.ToolExecutionException;
import org.springframework.stereotype.Component;

import java.util.*;

/**
 * Built-in tool: {@code query_json_column}
 *
 * <p>Queries a JSON-typed column using database-native JSON path expressions,
 * returning extracted scalar values as flat rows.  Supports Oracle, PostgreSQL
 * (JSONB), and MSSQL {@code JSON_VALUE}.
 *
 * <h2>Parameters</h2>
 * <ul>
 *   <li>{@code connectionId} (required)</li>
 *   <li>{@code table} (required) — table containing the JSON column</li>
 *   <li>{@code jsonColumn} (required) — name of the JSON column</li>
 *   <li>{@code jsonPath} (required) — JSON path expression (e.g. {@code "$.user.name"})</li>
 *   <li>{@code schema} (optional)</li>
 *   <li>{@code filter} (optional) — SQL WHERE clause fragment appended to the query</li>
 *   <li>{@code limit} (optional, default 100)</li>
 * </ul>
 *
 * <h2>Database-specific syntax</h2>
 * <ul>
 *   <li><strong>PostgreSQL:</strong> {@code jsonb_path_query(col, '$.path')} or {@code col->>'key'}</li>
 *   <li><strong>Oracle:</strong>     {@code JSON_VALUE(col, '$.path')}</li>
 *   <li><strong>MSSQL:</strong>      {@code JSON_VALUE(col, '$.path')}</li>
 * </ul>
 *
 * <h2>Example</h2>
 * <pre>{@code
 * {"connectionId": "pg-analytics", "schema": "public",
 *  "table": "events", "jsonColumn": "payload",
 *  "jsonPath": "$.user.email", "limit": 50}
 * }</pre>
 *
 * @since 1.0.0
 */
@Component
public class QueryJsonColumnTool implements Tool {

    private static final String NAME      = "query_json_column";
    private static final int    DEF_LIMIT = 100;

    @Override public String getName() { return NAME; }

    @Override
    public String getDescription() {
        return "Query a JSON column using a JSON path expression and return "
            + "extracted values as flat rows. Supports Oracle, PostgreSQL JSONB, and MSSQL.";
    }

    @Override
    public ToolParameterSchema getParameterSchema() {
        return ToolParameterSchema.of(
            List.of(
                ToolParameter.required("connectionId", "string", "Active connection profile ID"),
                ToolParameter.required("table",        "string", "Table name"),
                ToolParameter.required("jsonColumn",   "string", "JSON column name"),
                ToolParameter.required("jsonPath",     "string", "JSON path expression (e.g. $.user.name)")
            ),
            List.of(
                ToolParameter.optional("schema", "string",  "Schema/owner name", null),
                ToolParameter.optional("filter", "string",  "Additional SQL WHERE clause fragment", null),
                ToolParameter.optional("limit",  "integer", "Max rows (default 100)", DEF_LIMIT)
            ),
            "{\"connectionId\":\"pg-analytics\",\"table\":\"events\"," +
            "\"jsonColumn\":\"payload\",\"jsonPath\":\"$.user.email\",\"limit\":50}"
        );
    }

    @Override
    public ToolResult execute(ToolExecutionContext ctx) throws ToolExecutionException {
        String table      = ctx.requireString("table");
        String jsonColumn = ctx.requireString("jsonColumn");
        String jsonPath   = ctx.requireString("jsonPath");
        String schema     = ctx.getString("schema", null);
        String filter     = ctx.getString("filter", null);
        int    limit      = ctx.getInt("limit", DEF_LIMIT);

        DatabaseType dbType = ctx.adapter().getDatabaseType();
        String qualifiedTable = schema != null ? schema + "." + table : table;
        String sql = buildJsonPathSql(dbType, qualifiedTable, jsonColumn, jsonPath, filter, limit);

        QueryResult result;
        try {
            result = ctx.adapter().executeQuery(sql, Map.of());
        } catch (Exception e) {
            throw new ToolExecutionException(NAME,
                "JSON path query failed for column '" + jsonColumn + "': " + e.getMessage(), e);
        }

        // Post-process: attempt to parse any extracted JSON values
        List<Map<String, Object>> processedRows = result.rows().stream().map(row -> {
            Map<String, Object> processed = new LinkedHashMap<>(row);
            processed.replaceAll((k, v) -> {
                if (v instanceof String s && JsonUtils.isValidJson(s)) {
                    try { return JsonUtils.fromJson(s, Object.class); }
                    catch (Exception ignored) { return v; }
                }
                return v;
            });
            return processed;
        }).toList();

        String explanation = String.format(
            "Extracted JSON path '%s' from column '%s' in '%s': %d row(s) returned.",
            jsonPath, jsonColumn, table, processedRows.size()
        );

        QueryResult finalResult = QueryResult.success(
            UUID.randomUUID().toString(), NAME,
            result.columns(), processedRows, sql, explanation, result.executionTimeMs()
        );

        return ToolResult.success(NAME, finalResult, explanation,
            Map.of("jsonPath",    jsonPath,
                   "jsonColumn",  jsonColumn,
                   "table",       table,
                   "dbType",      dbType.name(),
                   "generatedSql", sql));
    }

    // ── SQL Generation ────────────────────────────────────────────────────────

    /**
     * Builds a database-appropriate SQL query for JSON path extraction.
     */
    private String buildJsonPathSql(
        DatabaseType dbType,
        String qualifiedTable,
        String jsonColumn,
        String jsonPath,
        String filter,
        int limit
    ) {
        String extractExpr = buildExtractExpression(dbType, jsonColumn, jsonPath);
        String whereParts  = buildWhereClause(dbType, jsonColumn, filter);

        String baseSql = String.format(
            "SELECT %s AS json_value, %s AS source_row FROM %s%s",
            extractExpr, jsonColumn, qualifiedTable, whereParts
        );

        return SqlDialectHelper.applyLimit(baseSql, limit, dbType);
    }

    /** Builds the JSON extraction expression per database dialect. */
    private String buildExtractExpression(DatabaseType dbType, String column, String path) {
        return switch (dbType) {
            case POSTGRESQL -> {
                // Simple key paths use -> / ->> operator; full paths use jsonb_path_query
                if (path.startsWith("$.") && !path.contains("[")) {
                    String key = path.substring(2); // strip "$."
                    if (!key.contains(".")) {
                        yield SqlDialectHelper.pgJsonExtractText(column, key);
                    }
                }
                yield SqlDialectHelper.pgJsonPathQuery(column, path) + "::text";
            }
            case ORACLE -> "JSON_VALUE(" + column + ", '" + path + "')";
            case MSSQL  -> SqlDialectHelper.mssqlJsonValue(column, path);
        };
    }

    /** Builds a WHERE clause that pre-filters to rows containing valid JSON. */
    private String buildWhereClause(DatabaseType dbType, String column, String userFilter) {
        String jsonCheck = switch (dbType) {
            case POSTGRESQL -> column + " IS NOT NULL";
            case ORACLE     -> column + " IS JSON";
            case MSSQL      -> SqlDialectHelper.mssqlIsJson(column);
        };
        if (userFilter == null || userFilter.isBlank()) {
            return " WHERE " + jsonCheck;
        }
        return " WHERE " + jsonCheck + " AND (" + userFilter + ")";
    }
}
