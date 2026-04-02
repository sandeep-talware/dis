package com.dis.tools.builtin;

import com.dis.adapter.model.JsonColumnValue;
import com.dis.common.model.QueryResult;
import com.dis.common.util.JsonUtils;
import com.dis.tools.api.*;
import com.dis.tools.exception.ToolExecutionException;
import org.springframework.stereotype.Component;

import java.util.*;

/**
 * Built-in tool: {@code get_values}
 *
 * <p>Returns distinct values from a specific column — used for filter suggestions,
 * enum enumeration, and AI context enrichment.  JSON-valued columns are
 * automatically detected and returned as parsed nested objects rather than
 * raw strings.
 *
 * <h2>Parameters</h2>
 * <ul>
 *   <li>{@code connectionId} (required)</li>
 *   <li>{@code table} (required) — table name</li>
 *   <li>{@code column} (required) — column name</li>
 *   <li>{@code schema} (optional)</li>
 *   <li>{@code limit} (optional, default 20) — max distinct values to return</li>
 * </ul>
 *
 * <h2>Example</h2>
 * <pre>{@code
 * {"connectionId": "pg-analytics", "schema": "public",
 *  "table": "orders", "column": "status", "limit": 20}
 * }</pre>
 *
 * @since 1.0.0
 */
@Component
public class GetValuesTool implements Tool {

    private static final String NAME     = "get_values";
    private static final int    DEF_LIMIT = 20;
    private static final int    MAX_LIMIT = 500;

    @Override public String getName() { return NAME; }

    @Override
    public String getDescription() {
        return "Get distinct values of a column for filter suggestions and enum discovery. "
            + "JSON columns are automatically parsed and returned as structured objects.";
    }

    @Override
    public ToolParameterSchema getParameterSchema() {
        return ToolParameterSchema.of(
            List.of(
                ToolParameter.required("connectionId", "string", "Active connection profile ID"),
                ToolParameter.required("table",        "string", "Table name"),
                ToolParameter.required("column",       "string", "Column name")
            ),
            List.of(
                ToolParameter.optional("schema", "string",  "Schema/owner name", null),
                ToolParameter.optional("limit",  "integer", "Max distinct values (default 20)", DEF_LIMIT)
            ),
            "{\"connectionId\":\"pg-analytics\",\"schema\":\"public\"," +
            "\"table\":\"orders\",\"column\":\"status\",\"limit\":20}"
        );
    }

    @Override
    public ToolResult execute(ToolExecutionContext ctx) throws ToolExecutionException {
        String table  = ctx.requireString("table");
        String column = ctx.requireString("column");
        String schema = ctx.getString("schema", null);
        int limit     = Math.min(ctx.getInt("limit", DEF_LIMIT), MAX_LIMIT);

        List<Object> rawValues;
        try {
            rawValues = ctx.adapter().getValues(schema, table, column, limit);
        } catch (Exception e) {
            throw new ToolExecutionException(NAME,
                "Failed to retrieve values for column '" + column + "' in '" + table + "': "
                + e.getMessage(), e);
        }

        boolean hasJsonValues = false;
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Object raw : rawValues) {
            Map<String, Object> row = new LinkedHashMap<>();
            if (raw instanceof JsonColumnValue jcv) {
                // JSON column — expose parsed structure
                row.put("value",       jcv.parsedJson() != null ? jcv.parsedJson() : jcv.rawValue());
                row.put("raw_json",    jcv.rawValue());
                row.put("is_json",     true);
                row.put("json_array",  jcv.isJsonArray());
                row.put("json_paths",  jcv.availablePaths());
                hasJsonValues = true;
            } else {
                row.put("value",    raw);
                row.put("is_json",  false);
                row.put("raw_json", null);
            }
            rows.add(row);
        }

        List<String> colNames = hasJsonValues
            ? List.of("value", "raw_json", "is_json", "json_array", "json_paths")
            : List.of("value");

        // Simplify rows when there are no JSON values
        if (!hasJsonValues) {
            rows = rawValues.stream().map(v -> {
                Map<String, Object> r = new LinkedHashMap<>();
                r.put("value", v);
                return r;
            }).toList();
        }

        String explanation = String.format(
            "Found %d distinct value(s) for column '%s.%s'%s.",
            rows.size(), table, column,
            hasJsonValues ? " (JSON column detected)" : ""
        );

        QueryResult result = QueryResult.success(
            UUID.randomUUID().toString(), NAME, colNames, rows, null, explanation, 0L);

        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("table",         table);
        meta.put("column",        column);
        meta.put("schema",        schema);
        meta.put("valueCount",    rows.size());
        meta.put("hasJsonValues", hasJsonValues);

        return ToolResult.success(NAME, result, explanation, meta);
    }
}
