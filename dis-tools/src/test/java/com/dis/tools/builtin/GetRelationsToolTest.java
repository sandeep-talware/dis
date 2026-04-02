package com.dis.tools.builtin;

import com.dis.adapter.strategy.DatabaseAdapter;
import com.dis.common.enums.ToolCategory;
import com.dis.common.model.Relation;
import org.junit.jupiter.api.*;
import org.mockito.*;

import java.util.List;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Unit tests for the get-relations aspect of SchemaBrowserTool.
 */
@DisplayName("GetRelationsTool (SchemaBrowserTool) — unit tests")
class GetRelationsToolTest {

    @Mock DatabaseAdapter mockAdapter;
    SchemaBrowserTool tool;

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);
        tool = new SchemaBrowserTool();
    }

    @Test
    @DisplayName("execute(list_relations) returns FK relations from adapter.getRelations()")
    void execute_listRelations_returnsFKs() throws Exception {
        var relations = List.of(
                new Relation("fk_orders_customer", "orders", "customer_id", "customers", "id", "FK"),
                new Relation("fk_orders_product", "orders", "product_id", "products", "id", "FK")
        );
        when(mockAdapter.getRelations("public", "orders")).thenReturn(relations);

        var result = tool.execute(
                new SchemaBrowserTool.Params("c", "list_relations", null, "orders", "public"),
                mockAdapter
        );

        assertThat(result.success()).isTrue();
        assertThat(result.data().rows()).hasSize(2);
        assertThat(result.data().rows().get(0).get("fromTable")).isEqualTo("orders");
    }

    @Test
    @DisplayName("execute(list_relations) returns empty list when table has no FKs")
    void execute_listRelations_noFks() throws Exception {
        when(mockAdapter.getRelations(any(), any())).thenReturn(List.of());

        var result = tool.execute(
                new SchemaBrowserTool.Params("c", "list_relations", null, "standalone_table", null),
                mockAdapter
        );

        assertThat(result.success()).isTrue();
        assertThat(result.data().rows()).isEmpty();
    }

    @Test
    @DisplayName("execute(list_relations) returns failure when adapter throws")
    void execute_listRelations_adapterThrows() throws Exception {
        when(mockAdapter.getRelations(any(), any()))
                .thenThrow(new RuntimeException("IR-4043: no relation metadata available"));

        var result = tool.execute(
                new SchemaBrowserTool.Params("c", "list_relations", null, "table", null),
                mockAdapter
        );

        assertThat(result.success()).isFalse();
        assertThat(result.error()).contains("IR-4043");
    }

    @Test
    @DisplayName("result columns include constraintName, fromTable, fromColumn, toTable, toColumn, relationType")
    void execute_listRelations_columnsPresent() throws Exception {
        when(mockAdapter.getRelations(any(), any())).thenReturn(
                List.of(new Relation("fk_test", "a", "a_id", "b", "id", "FK")));

        var result = tool.execute(
                new SchemaBrowserTool.Params("c", "list_relations", null, "a", null),
                mockAdapter
        );

        var row = result.data().rows().get(0);
        assertThat(row).containsKeys("constraintName", "fromTable", "fromColumn", "toTable", "toColumn", "relationType");
    }

    @Test
    @DisplayName("tool name() is 'schema_browser' and category() is SCHEMA")
    void toolMetadata() {
        assertThat(tool.name()).isEqualTo("schema_browser");
        assertThat(tool.category()).isEqualTo(ToolCategory.SCHEMA);
    }

    @Test
    @DisplayName("execute with unsupported action returns failure gracefully")
    void execute_unknownAction_failure() throws Exception {
        var result = tool.execute(
                new SchemaBrowserTool.Params("c", "unknown_action", null, null, null),
                mockAdapter
        );
        assertThat(result.success()).isFalse();
    }
}
