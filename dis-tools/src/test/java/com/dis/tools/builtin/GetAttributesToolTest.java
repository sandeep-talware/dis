package com.dis.tools.builtin;

import com.dis.adapter.strategy.DatabaseAdapter;
import com.dis.common.enums.ToolCategory;
import com.dis.common.model.ColumnAttribute;
import org.junit.jupiter.api.*;
import org.mockito.*;

import java.util.List;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Unit tests for SchemaBrowserTool — specifically the describeTable / getAttributes action.
 */
@DisplayName("GetAttributesTool (SchemaBrowserTool) — unit tests")
class GetAttributesToolTest {

    @Mock DatabaseAdapter mockAdapter;

    SchemaBrowserTool tool;

    private ColumnAttribute col(String name, String type, boolean pk) {
        return new ColumnAttribute(name, type, 1, true, pk, false, null, null, null, null, null);
    }

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);
        tool = new SchemaBrowserTool();
    }

    @Test
    @DisplayName("execute(describeTable) returns columns from adapter.describeTable()")
    void execute_describeTable_returnsColumns() throws Exception {
        var columns = List.of(
                col("id", "INTEGER", true),
                col("email", "VARCHAR", false)
        );
        when(mockAdapter.describeTable("public", "users")).thenReturn(columns);

        var params = new SchemaBrowserTool.Params("conn1", "describe_table", null, "users", "public");
        var result = tool.execute(params, mockAdapter);

        assertThat(result.success()).isTrue();
        assertThat(result.data().rows()).hasSize(2);
    }

    @Test
    @DisplayName("execute(describeTable) marks primary key column correctly")
    void execute_describeTable_primaryKeyFlagged() throws Exception {
        when(mockAdapter.describeTable(any(), any())).thenReturn(
                List.of(col("id", "BIGINT", true))
        );

        var result = tool.execute(
                new SchemaBrowserTool.Params("c", "describe_table", null, "orders", null),
                mockAdapter
        );

        assertThat(result.data().rows().get(0).get("primaryKey")).isEqualTo(true);
    }

    @Test
    @DisplayName("execute(describeTable) returns failure when adapter throws")
    void execute_describeTable_adapterThrows() throws Exception {
        when(mockAdapter.describeTable(any(), any()))
                .thenThrow(new RuntimeException("Table not found: unknown_table"));

        var result = tool.execute(
                new SchemaBrowserTool.Params("c", "describe_table", null, "unknown_table", null),
                mockAdapter
        );

        assertThat(result.success()).isFalse();
        assertThat(result.error()).contains("unknown_table");
    }

    @Test
    @DisplayName("execute(listSchemas) delegates to adapter.listSchemas()")
    void execute_listSchemas() throws Exception {
        when(mockAdapter.listSchemas()).thenReturn(List.of("public", "hr", "sales"));

        var result = tool.execute(
                new SchemaBrowserTool.Params("c", "list_schemas", null, null, null),
                mockAdapter
        );

        assertThat(result.success()).isTrue();
        assertThat(result.data().rows()).hasSize(3);
    }

    @Test
    @DisplayName("execute(listTables) delegates to adapter.listTables(schema)")
    void execute_listTables() throws Exception {
        when(mockAdapter.listTables("public")).thenReturn(
                List.of(
                        new com.dis.common.model.SchemaObject("orders", "TABLE", "public", null, java.util.Map.of()),
                        new com.dis.common.model.SchemaObject("customers", "TABLE", "public", null, java.util.Map.of())
                )
        );

        var result = tool.execute(
                new SchemaBrowserTool.Params("c", "list_tables", null, null, "public"),
                mockAdapter
        );

        assertThat(result.success()).isTrue();
        assertThat(result.data().rows()).hasSize(2);
    }

    @Test
    @DisplayName("tool name() returns 'schema_browser'")
    void toolName() {
        assertThat(tool.name()).isEqualTo("schema_browser");
    }

    @Test
    @DisplayName("tool category() returns SCHEMA")
    void toolCategory() {
        assertThat(tool.category()).isEqualTo(ToolCategory.SCHEMA);
    }
}
