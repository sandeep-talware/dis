package com.dis.tools.builtin;

import com.dis.common.model.QueryResult;
import com.dis.common.model.SchemaObject;
import com.dis.tools.api.*;
import com.dis.tools.exception.ToolExecutionException;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.stream.Collectors;

/**
 * Built-in tool: {@code get_objects}
 *
 * <p>Lists all schema objects (tables, views, indexes, sequences) visible to
 * the connected user in a given schema.
 *
 * <h2>Parameters</h2>
 * <ul>
 *   <li>{@code connectionId} (required) — identifies the active connection profile.</li>
 *   <li>{@code schema} (optional) — schema/owner name; uses connection default if absent.</li>
 * </ul>
 *
 * <h2>Example invocation</h2>
 * <pre>{@code
 * {"connectionId": "pg-analytics", "schema": "public"}
 * }</pre>
 *
 * @since 1.0.0
 */
@Component
public class GetObjectsTool implements Tool {

    private static final String NAME = "get_objects";

    @Override
    public String getName() { return NAME; }

    @Override
    public String getDescription() {
        return "List all tables, views, indexes, and sequences in a database schema.";
    }

    @Override
    public ToolParameterSchema getParameterSchema() {
        return ToolParameterSchema.of(
            List.of(ToolParameter.required("connectionId", "string", "Active connection profile ID")),
            List.of(ToolParameter.optional("schema", "string", "Schema/owner name", null)),
            "{\"connectionId\":\"pg-analytics\",\"schema\":\"public\"}"
        );
    }

    /**
     * Retrieves schema objects from the active database adapter.
     *
     * <p>Returns a {@link QueryResult} with columns:
     * {@code name, type, schema, remarks, properties}.
     * The {@code metadata} map includes a breakdown of object counts by type
     * (e.g. {@code {"TABLE": 12, "VIEW": 3}}).
     *
     * @param ctx execution context with adapter and parameters
     * @return tool result containing the object list
     * @throws ToolExecutionException if the adapter call fails
     */
    @Override
    public ToolResult execute(ToolExecutionContext ctx) throws ToolExecutionException {
        String schema = ctx.getString("schema", null);

        List<SchemaObject> objects;
        try {
            objects = ctx.adapter().getObjects(schema);
        } catch (Exception e) {
            throw new ToolExecutionException(NAME,
                "Failed to retrieve objects" + (schema != null ? " for schema '" + schema + "'" : "")
                + ": " + e.getMessage(), e);
        }

        if (objects.isEmpty()) {
            return ToolResult.success(NAME,
                QueryResult.success(UUID.randomUUID().toString(), NAME,
                    List.of("name", "type", "schema", "remarks"),
                    List.of(), null,
                    "No objects found" + (schema != null ? " in schema '" + schema + "'" : ""),
                    0L),
                "No objects found" + (schema != null ? " in schema '" + schema + "'" : "."));
        }

        // Build rows
        List<Map<String, Object>> rows = objects.stream().map(o -> {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("name",       o.name());
            row.put("type",       o.type());
            row.put("schema",     o.schema());
            row.put("remarks",    o.remarks());
            row.put("properties", o.properties().isEmpty() ? null : o.properties().toString());
            return (Map<String, Object>) row;
        }).toList();

        // Type breakdown for metadata
        Map<String, Long> byType = objects.stream()
            .collect(Collectors.groupingBy(SchemaObject::type, Collectors.counting()));

        String explanation = String.format(
            "Found %d object(s) in schema '%s': %s",
            objects.size(),
            schema != null ? schema : "default",
            byType.entrySet().stream()
                .map(e -> e.getValue() + " " + e.getKey().toLowerCase() + "(s)")
                .collect(Collectors.joining(", "))
        );

        QueryResult result = QueryResult.success(
            UUID.randomUUID().toString(), NAME,
            List.of("name", "type", "schema", "remarks", "properties"),
            rows, null, explanation, 0L
        );

        return ToolResult.success(NAME, result, explanation,
            Map.of("totalObjects", objects.size(), "byType", byType,
                   "schema", schema != null ? schema : "default"));
    }
}
