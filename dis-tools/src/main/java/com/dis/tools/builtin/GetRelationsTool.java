package com.dis.tools.builtin;

import com.dis.common.model.QueryResult;
import com.dis.common.model.Relation;
import com.dis.tools.api.*;
import com.dis.tools.exception.ToolExecutionException;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.stream.Collectors;

/**
 * Built-in tool: {@code get_relations}
 *
 * <p>Retrieves all referential-integrity relationships (FK, PK, UK) for a
 * specified table, formatted with direction context (parent / child).
 *
 * <h2>Parameters</h2>
 * <ul>
 *   <li>{@code connectionId} (required)</li>
 *   <li>{@code objectName} (required) — table name to inspect</li>
 *   <li>{@code schema} (optional)</li>
 * </ul>
 *
 * <h2>Example</h2>
 * <pre>{@code
 * {"connectionId": "pg-analytics", "schema": "public", "objectName": "order_items"}
 * }</pre>
 *
 * @since 1.0.0
 */
@Component
public class GetRelationsTool implements Tool {

    private static final String NAME = "get_relations";

    @Override public String getName() { return NAME; }

    @Override
    public String getDescription() {
        return "List all foreign key, primary key, and unique constraint relationships "
            + "for a table, showing parent-child direction.";
    }

    @Override
    public ToolParameterSchema getParameterSchema() {
        return ToolParameterSchema.of(
            List.of(
                ToolParameter.required("connectionId", "string", "Active connection profile ID"),
                ToolParameter.required("objectName",   "string", "Table name")
            ),
            List.of(ToolParameter.optional("schema", "string", "Schema/owner name", null)),
            "{\"connectionId\":\"pg-analytics\",\"schema\":\"public\",\"objectName\":\"order_items\"}"
        );
    }

    @Override
    public ToolResult execute(ToolExecutionContext ctx) throws ToolExecutionException {
        String objectName = ctx.requireString("objectName");
        String schema     = ctx.getString("schema", null);

        List<Relation> relations;
        try {
            relations = ctx.adapter().getRelations(schema, objectName);
        } catch (Exception e) {
            throw new ToolExecutionException(NAME,
                "Failed to retrieve relations for '" + objectName + "': " + e.getMessage(), e);
        }

        if (relations.isEmpty()) {
            return ToolResult.success(NAME,
                QueryResult.success(UUID.randomUUID().toString(), NAME,
                    List.of("constraint_name", "from_table", "from_column",
                            "to_table", "to_column", "type", "direction"),
                    List.of(), null, "No relations found for '" + objectName + "'", 0L),
                "No foreign key, primary key, or unique constraints found for '" + objectName + "'.");
        }

        List<Map<String, Object>> rows = relations.stream().map(r -> {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("constraint_name", r.constraintName());
            row.put("from_table",      r.fromTable());
            row.put("from_column",     r.fromColumn());
            row.put("to_table",        r.toTable());
            row.put("to_column",       r.toColumn());
            row.put("type",            r.relationType());
            // Direction: 'child→parent' for FK, 'self' for PK/UK
            row.put("direction", r.isForeignKey()
                ? r.fromTable() + " → " + r.toTable()
                : "self (" + objectName + ")");
            return (Map<String, Object>) row;
        }).toList();

        Map<String, Long> byType = relations.stream()
            .collect(Collectors.groupingBy(Relation::relationType, Collectors.counting()));

        long fkCount = relations.stream().filter(Relation::isForeignKey).count();
        long pkCount = relations.stream().filter(Relation::isPrimaryKey).count();

        String explanation = String.format(
            "Table '%s' has %d relation(s): %d FK, %d PK/UK.",
            objectName, relations.size(), fkCount, pkCount
        );

        QueryResult result = QueryResult.success(
            UUID.randomUUID().toString(), NAME,
            List.of("constraint_name", "from_table", "from_column",
                    "to_table", "to_column", "type", "direction"),
            rows, null, explanation, 0L
        );

        return ToolResult.success(NAME, result, explanation,
            Map.of("totalRelations", relations.size(), "byType", byType));
    }
}
