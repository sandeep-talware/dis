package com.dis.tools.builtin;

import com.dis.common.model.ColumnAttribute;
import com.dis.common.model.QueryResult;
import com.dis.tools.api.*;
import com.dis.tools.exception.ToolExecutionException;
import org.springframework.stereotype.Component;

import java.util.*;

/**
 * Built-in tool: {@code get_attributes}
 *
 * <p>Retrieves column-level metadata for a specific table or view, including
 * data types, nullability, primary keys, foreign keys, and default values.
 * PK and FK columns are highlighted in the result metadata.
 *
 * <h2>Parameters</h2>
 * <ul>
 *   <li>{@code connectionId} (required)</li>
 *   <li>{@code objectName} (required) — table or view name</li>
 *   <li>{@code schema} (optional) — schema/owner; uses connection default if absent</li>
 * </ul>
 *
 * <h2>Example</h2>
 * <pre>{@code
 * {"connectionId": "oracle-dwh", "schema": "SALES", "objectName": "ORDERS"}
 * }</pre>
 *
 * @since 1.0.0
 */
@Component
public class GetAttributesTool implements Tool {

    private static final String NAME = "get_attributes";

    @Override public String getName() { return NAME; }

    @Override
    public String getDescription() {
        return "Describe all columns of a table or view including data types, "
            + "nullability, primary keys, and foreign key references.";
    }

    @Override
    public ToolParameterSchema getParameterSchema() {
        return ToolParameterSchema.of(
            List.of(
                ToolParameter.required("connectionId", "string", "Active connection profile ID"),
                ToolParameter.required("objectName",   "string", "Table or view name")
            ),
            List.of(ToolParameter.optional("schema", "string", "Schema/owner name", null)),
            "{\"connectionId\":\"oracle-dwh\",\"schema\":\"SALES\",\"objectName\":\"ORDERS\"}"
        );
    }

    @Override
    public ToolResult execute(ToolExecutionContext ctx) throws ToolExecutionException {
        String objectName = ctx.requireString("objectName");
        String schema     = ctx.getString("schema", null);

        List<ColumnAttribute> columns;
        try {
            columns = ctx.adapter().getAttributes(schema, objectName);
        } catch (Exception e) {
            throw new ToolExecutionException(NAME,
                "Failed to retrieve attributes for '" + objectName + "': " + e.getMessage(), e);
        }

        if (columns.isEmpty()) {
            return ToolResult.failure(NAME,
                "No columns found for '" + objectName + "'" +
                (schema != null ? " in schema '" + schema + "'" : ""));
        }

        List<String> colNames = List.of(
            "column_name", "data_type", "ordinal_position", "nullable",
            "primary_key", "foreign_key", "referenced_table", "referenced_column",
            "char_max_length", "numeric_precision", "default_value"
        );

        List<Map<String, Object>> rows = columns.stream().map(c -> {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("column_name",       c.columnName());
            row.put("data_type",         c.typeSummary());
            row.put("ordinal_position",  c.ordinalPosition());
            row.put("nullable",          c.nullable() ? "YES" : "NO");
            row.put("primary_key",       c.primaryKey() ? "PK" : "");
            row.put("foreign_key",       c.foreignKey() ? "FK" : "");
            row.put("referenced_table",  c.referencedTable());
            row.put("referenced_column", c.referencedColumn());
            row.put("char_max_length",   c.charMaxLength());
            row.put("numeric_precision", c.numericPrecision());
            row.put("default_value",     c.defaultValue());
            return (Map<String, Object>) row;
        }).toList();

        List<String> pkColumns = columns.stream()
            .filter(ColumnAttribute::primaryKey).map(ColumnAttribute::columnName).toList();
        List<String> fkColumns = columns.stream()
            .filter(ColumnAttribute::foreignKey).map(ColumnAttribute::columnName).toList();

        String explanation = String.format(
            "Table '%s' has %d column(s). PK: [%s]. FK: [%s].",
            objectName, columns.size(),
            String.join(", ", pkColumns),
            String.join(", ", fkColumns)
        );

        QueryResult result = QueryResult.success(
            UUID.randomUUID().toString(), NAME, colNames, rows, null, explanation, 0L);

        return ToolResult.success(NAME, result, explanation,
            Map.of("totalColumns", columns.size(),
                   "primaryKeyColumns", pkColumns,
                   "foreignKeyColumns", fkColumns,
                   "objectName", objectName));
    }
}
