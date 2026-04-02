package com.dis.tools.builtin;
import com.dis.adapter.factory.DatabaseAdapterFactory;
import com.dis.common.enums.ToolCategory;
import com.dis.common.model.ConnectionProfile;
import com.dis.tools.plugin.Tool;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import java.util.Map;
/** Built-in tool: tests a database connection and returns latency. */
@Component
@RequiredArgsConstructor
public class TestConnectionTool implements Tool<TestConnectionTool.Params, Map<String, Object>> {
    public record Params(String connectionId) {}
    private final DatabaseAdapterFactory adapterFactory;
    @Override public String name()           { return "test_connection"; }
    @Override public ToolCategory category() { return ToolCategory.SCHEMA; }
    @Override public String description()    { return "Test the database connection and return status and latency."; }
    @Override public Class<Params> parameterType() { return Params.class; }
    @Override
    public Map<String, Object> execute(ConnectionProfile conn, Params p) {
        long start = System.currentTimeMillis();
        adapterFactory.create(conn).testConnection(conn);
        return Map.of("status", "OK", "latencyMs", System.currentTimeMillis() - start, "connectionId", conn.id());
    }
}
