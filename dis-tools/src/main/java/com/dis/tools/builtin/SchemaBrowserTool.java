package com.dis.tools.builtin;
import com.dis.adapter.factory.DatabaseAdapterFactory;
import com.dis.common.enums.ToolCategory;
import com.dis.common.model.ConnectionProfile;
import com.dis.tools.plugin.Tool;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import java.util.Map;
/** Built-in tool: browses schemas, tables, and columns. */
@Component
@RequiredArgsConstructor
public class SchemaBrowserTool implements Tool<SchemaBrowserTool.Params, Map<String, Object>> {
    public record Params(String schema, String table) {}
    private final DatabaseAdapterFactory adapterFactory;
    @Override public String name()           { return "schema_browser"; }
    @Override public ToolCategory category() { return ToolCategory.SCHEMA; }
    @Override public String description()    { return "List schemas, tables, and column details."; }
    @Override public Class<Params> parameterType() { return Params.class; }
    @Override
    public Map<String, Object> execute(ConnectionProfile conn, Params p) {
        var adapter = adapterFactory.create(conn);
        if (p.schema() == null) return Map.of("schemas", adapter.listSchemas(conn));
        if (p.table() == null)  return Map.of("tables",  adapter.listTables(conn, p.schema()));
        return Map.of("columns", adapter.describeTable(conn, p.schema(), p.table()));
    }
}
