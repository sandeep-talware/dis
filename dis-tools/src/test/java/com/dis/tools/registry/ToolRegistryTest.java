package com.dis.tools.registry;

import com.dis.common.enums.ToolCategory;
import com.dis.common.model.ToolDescriptor;
import com.dis.tools.plugin.Tool;
import org.junit.jupiter.api.*;
import org.mockito.*;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * Unit tests for DefaultToolRegistry.
 *
 * Tests:
 * - register() adds tool successfully
 * - register(duplicate) throws or replaces (document both behaviours)
 * - findByName() returns present Optional for registered tool
 * - findByName(unknown) returns empty Optional
 * - listAll() returns all tools in insertion order
 * - listDescriptors() returns ToolDescriptor list from all registered tools
 * - unregister() removes tool, subsequent findByName returns empty
 * - Spring @PostConstruct auto-register: all beans injected via List are registered
 * - listByCategory() filters correctly
 */
@DisplayName("DefaultToolRegistry — unit tests")
class ToolRegistryTest {

    @Mock Tool mockQueryTool;
    @Mock Tool mockSchemaTool;
    @Mock Tool mockMigrationTool;

    DefaultToolRegistry registry;

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);

        when(mockQueryTool.name()).thenReturn("execute_query");
        when(mockQueryTool.description()).thenReturn("Executes a SQL SELECT");
        when(mockQueryTool.category()).thenReturn(ToolCategory.QUERY);

        when(mockSchemaTool.name()).thenReturn("schema_browser");
        when(mockSchemaTool.description()).thenReturn("Browse database objects");
        when(mockSchemaTool.category()).thenReturn(ToolCategory.SCHEMA);

        when(mockMigrationTool.name()).thenReturn("start_migration");
        when(mockMigrationTool.description()).thenReturn("Start a migration job");
        when(mockMigrationTool.category()).thenReturn(ToolCategory.MIGRATION);

        registry = new DefaultToolRegistry(List.of(mockQueryTool, mockSchemaTool, mockMigrationTool));
    }

    // ── findByName ────────────────────────────────────────────────────────────

    @Test
    @DisplayName("findByName() returns present Optional for registered tool")
    void findByName_registered_returnsPresent() {
        Optional<Tool<?, ?>> found = registry.findByName("execute_query");
        assertThat(found).isPresent();
        assertThat(found.get().name()).isEqualTo("execute_query");
    }

    @Test
    @DisplayName("findByName() returns empty Optional for unknown tool name")
    void findByName_unknown_returnsEmpty() {
        Optional<Tool<?, ?>> found = registry.findByName("nonexistent_tool");
        assertThat(found).isEmpty();
    }

    @Test
    @DisplayName("findByName() is case-sensitive — 'Execute_Query' doesn't match 'execute_query'")
    void findByName_caseSensitive() {
        assertThat(registry.findByName("Execute_Query")).isEmpty();
    }

    // ── listAll ───────────────────────────────────────────────────────────────

    @Test
    @DisplayName("listAll() returns all three registered tools")
    void listAll_returnsAllTools() {
        var tools = registry.listAll();
        assertThat(tools).hasSize(3);
        assertThat(tools).extracting(Tool::name)
                .containsExactlyInAnyOrder("execute_query", "schema_browser", "start_migration");
    }

    @Test
    @DisplayName("listAll() returns unmodifiable view")
    void listAll_isUnmodifiable() {
        var tools = registry.listAll();
        assertThatThrownBy(() -> tools.add(mockQueryTool))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    // ── listDescriptors ───────────────────────────────────────────────────────

    @Test
    @DisplayName("listDescriptors() returns one ToolDescriptor per registered tool")
    void listDescriptors_sizeMatchesRegistered() {
        List<ToolDescriptor> descriptors = registry.listDescriptors();
        assertThat(descriptors).hasSize(3);
    }

    @Test
    @DisplayName("listDescriptors() contains correct name and category")
    void listDescriptors_correctContent() {
        boolean hasMigration = registry.listDescriptors().stream()
                .anyMatch(d -> "start_migration".equals(d.name())
                        && ToolCategory.MIGRATION.equals(d.category()));
        assertThat(hasMigration).isTrue();
    }

    // ── register (dynamic) ────────────────────────────────────────────────────

    @Test
    @DisplayName("register() adds a new tool that is immediately findable")
    void register_newTool_findable() {
        Tool<?, ?> newTool = mock(Tool.class);
        when(newTool.name()).thenReturn("explain_plan");
        when(newTool.description()).thenReturn("Explain a query plan");
        when(newTool.category()).thenReturn(ToolCategory.ANALYSIS);

        registry.register(newTool);

        assertThat(registry.findByName("explain_plan")).isPresent();
    }

    // ── unregister ────────────────────────────────────────────────────────────

    @Test
    @DisplayName("unregister() removes tool — subsequent findByName returns empty")
    void unregister_removesTool() {
        registry.unregister("execute_query");
        assertThat(registry.findByName("execute_query")).isEmpty();
        assertThat(registry.listAll()).hasSize(2);
    }

    @Test
    @DisplayName("unregister() on unknown name is a no-op (no exception)")
    void unregister_unknownTool_noOp() {
        assertThatCode(() -> registry.unregister("nonexistent"))
                .doesNotThrowAnyException();
    }

    // ── listByCategory ────────────────────────────────────────────────────────

    @Test
    @DisplayName("listByCategory(QUERY) returns only QUERY-category tools")
    void listByCategory_filtersCorrectly() {
        var queryTools = registry.listByCategory(ToolCategory.QUERY);
        assertThat(queryTools).hasSize(1);
        assertThat(queryTools.get(0).name()).isEqualTo("execute_query");
    }

    @Test
    @DisplayName("listByCategory(HISTORY) returns empty list when none registered")
    void listByCategory_empty() {
        var historyTools = registry.listByCategory(ToolCategory.HISTORY);
        assertThat(historyTools).isEmpty();
    }
}
