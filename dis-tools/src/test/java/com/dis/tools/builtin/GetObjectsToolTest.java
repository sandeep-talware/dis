package com.dis.tools.builtin;

import com.dis.adapter.strategy.DatabaseAdapter;
import com.dis.common.model.ConnectionProfile;
import com.dis.common.model.QueryResult;
import org.junit.jupiter.api.*;
import org.mockito.*;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Unit tests for ExecuteQueryTool (GetObjectsTool / execute_query tool).
 *
 * Tests:
 * - execute() calls adapter.executeQuery() with the provided SQL
 * - Result is correctly mapped to ToolResult wrapper
 * - Empty result set returns success with empty rows
 * - Adapter exception propagates as ToolResult.success=false
 * - Tool name() and category() return correct constants
 * - executeQuery sanitizes semicolons / trailing whitespace
 * - Multiple columns are preserved in order
 */
@DisplayName("ExecuteQueryTool — unit tests")
class GetObjectsToolTest {

    @Mock DatabaseAdapter mockAdapter;

    ExecuteQueryTool tool;

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);
        tool = new ExecuteQueryTool();
    }

    private QueryResult buildResult(int rows) {
        var rowData = java.util.stream.IntStream.range(0, rows)
                .mapToObj(i -> Map.<String, Object>of("id", i, "name", "item_" + i))
                .toList();
        return new QueryResult(
                "req-1", com.dis.common.enums.QueryStatus.SUCCESS,
                "execute_query", rowData, List.of("id", "name"),
                "SELECT * FROM test", null, 42L, null,
                java.time.Instant.now().toString(), rows > 1000
        );
    }

    // ── execute ───────────────────────────────────────────────────────────────

    @Test
    @DisplayName("execute() calls adapter.executeQuery with the given SQL")
    void execute_callsAdapterExecuteQuery() throws Exception {
        String sql = "SELECT * FROM employees";
        when(mockAdapter.executeQuery(sql)).thenReturn(buildResult(3));

        var params  = new ExecuteQueryTool.Params("conn1", sql);
        var result  = tool.execute(params, mockAdapter);

        verify(mockAdapter).executeQuery(sql);
        assertThat(result.success()).isTrue();
        assertThat(result.data().rows()).hasSize(3);
    }

    @Test
    @DisplayName("execute() returns success=true for empty result set")
    void execute_emptyResultSet_success() throws Exception {
        when(mockAdapter.executeQuery(anyString())).thenReturn(buildResult(0));

        var result = tool.execute(new ExecuteQueryTool.Params("conn1", "SELECT 1 WHERE 1=0"), mockAdapter);

        assertThat(result.success()).isTrue();
        assertThat(result.data().rows()).isEmpty();
    }

    @Test
    @DisplayName("execute() propagates adapter exception as failure result")
    void execute_adapterThrows_failureResult() throws Exception {
        when(mockAdapter.executeQuery(anyString()))
                .thenThrow(new RuntimeException("ORA-00942: table or view does not exist"));

        var result = tool.execute(new ExecuteQueryTool.Params("conn1", "SELECT * FROM nonexistent"), mockAdapter);

        assertThat(result.success()).isFalse();
        assertThat(result.error()).contains("ORA-00942");
    }

    @Test
    @DisplayName("execute() trims leading/trailing whitespace from SQL")
    void execute_trimsSql() throws Exception {
        when(mockAdapter.executeQuery("SELECT id FROM t")).thenReturn(buildResult(1));

        tool.execute(new ExecuteQueryTool.Params("conn1", "  SELECT id FROM t  "), mockAdapter);

        verify(mockAdapter).executeQuery("SELECT id FROM t");
    }

    // ── Tool metadata ─────────────────────────────────────────────────────────

    @Test
    @DisplayName("name() returns 'execute_query'")
    void name_constant() {
        assertThat(tool.name()).isEqualTo("execute_query");
    }

    @Test
    @DisplayName("category() returns QUERY")
    void category_query() {
        assertThat(tool.category()).isEqualTo(com.dis.common.enums.ToolCategory.QUERY);
    }

    @Test
    @DisplayName("description() is non-blank and describes the tool purpose")
    void description_nonBlank() {
        assertThat(tool.description()).isNotBlank();
        assertThat(tool.description().toLowerCase()).contains("sql");
    }

    // ── Column order ──────────────────────────────────────────────────────────

    @Test
    @DisplayName("execute() preserves column order from QueryResult")
    void execute_preservesColumnOrder() throws Exception {
        QueryResult ordered = new QueryResult(
                "r1", com.dis.common.enums.QueryStatus.SUCCESS,
                "execute_query",
                List.of(Map.of("z_col", 1, "a_col", 2)),
                List.of("z_col", "a_col"),   // explicit order
                "SELECT z_col, a_col FROM t",
                null, 10L, null, java.time.Instant.now().toString(), false
        );
        when(mockAdapter.executeQuery(anyString())).thenReturn(ordered);

        var result = tool.execute(new ExecuteQueryTool.Params("c", "SELECT z_col, a_col FROM t"), mockAdapter);

        assertThat(result.data().columns()).containsExactly("z_col", "a_col");
    }
}
