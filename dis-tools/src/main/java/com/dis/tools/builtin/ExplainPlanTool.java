package com.dis.tools.builtin;
import com.dis.adapter.factory.DatabaseAdapterFactory;
import com.dis.common.enums.ToolCategory;
import com.dis.common.model.ConnectionProfile;
import com.dis.tools.plugin.Tool;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
/** Built-in tool: returns the execution plan for a SQL statement. */
@Component
@RequiredArgsConstructor
public class ExplainPlanTool implements Tool<ExplainPlanTool.Params, String> {
    public record Params(String sql) {}
    private final DatabaseAdapterFactory adapterFactory;
    @Override public String name()           { return "explain_plan"; }
    @Override public ToolCategory category() { return ToolCategory.ANALYSIS; }
    @Override public String description()    { return "Return the database execution plan (EXPLAIN) for a SQL statement."; }
    @Override public Class<Params> parameterType() { return Params.class; }
    @Override public String execute(ConnectionProfile conn, Params p) {
        return adapterFactory.create(conn).explainQuery(conn, p.sql());
    }
}
