package com.dis.ai.router;

import com.dis.common.model.ConnectionProfile;
import com.dis.common.model.IntentResult;
import com.dis.common.model.QueryResult;
import com.dis.tools.plugin.Tool;
import com.dis.tools.registry.ToolRegistry;
import org.junit.jupiter.api.*;
import org.mockito.*;

import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Unit tests for DefaultToolRouter.
 *
 * Tests:
 * - route() finds tool by name from registry and invokes it
 * - route() returns failure result when tool not found
 * - route() passes deserialized parameters to tool.execute()
 * - route() propagates tool execution exception as error result
 * - route() wraps result correctly in QueryResponse shape
 * - Null IntentResult throws IllegalArgumentException
 */
@DisplayName("DefaultToolRouter — unit tests")
class ToolRouterTest {

    @Mock ToolRegistry          mockRegistry;
    @Mock Tool<Object, Object>  mockTool;
    @Mock ConnectionProfile     mockProfile;

    DefaultToolRouter router;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        MockitoAnnotations.openMocks(this);
        router = new DefaultToolRouter(mockRegistry);
    }

    // ── happy path ────────────────────────────────────────────────────────────

    @Test
    @DisplayName("route() finds tool by name and executes it")
    void route_happyPath_executesTool() throws Exception {
        var intentResult = new IntentResult(
                "execute_query",
                Map.of("sql", "SELECT 1", "connectionId", "conn1"),
                0.9
        );
        var queryResult = new QueryResult(
                "r1", com.dis.common.enums.QueryStatus.SUCCESS, "execute_query",
                java.util.List.of(), java.util.List.of(), "SELECT 1", null, 5L, null,
                java.time.Instant.now().toString(), false
        );

        when(mockRegistry.findByName("execute_query")).thenReturn(Optional.of(mockTool));
        when(mockTool.execute(any(), any())).thenReturn(
                new com.dis.common.model.ToolResult(true, "execute_query", queryResult, "Done.", null, Map.of())
        );

        var response = router.route(intentResult, mockProfile);

        assertThat(response.toolUsed()).isEqualTo("execute_query");
        verify(mockTool).execute(any(), any());
    }

    // ── tool not found ────────────────────────────────────────────────────────

    @Test
    @DisplayName("route() returns error response when tool name not in registry")
    void route_toolNotFound_returnsError() {
        var intentResult = new IntentResult("unknown_tool", Map.of(), 0.6);
        when(mockRegistry.findByName("unknown_tool")).thenReturn(Optional.empty());

        var response = router.route(intentResult, mockProfile);

        assertThat(response.needsClarification()).isFalse();
        assertThat(response.data().error()).contains("unknown_tool");
    }

    // ── tool throws ───────────────────────────────────────────────────────────

    @Test
    @DisplayName("route() returns error result when tool.execute() throws")
    void route_toolThrows_returnsErrorResult() throws Exception {
        var intentResult = new IntentResult("execute_query", Map.of("sql", "SELECT BOOM"), 0.8);
        when(mockRegistry.findByName("execute_query")).thenReturn(Optional.of(mockTool));
        when(mockTool.execute(any(), any()))
                .thenThrow(new RuntimeException("Table BOOM does not exist"));

        var response = router.route(intentResult, mockProfile);

        assertThat(response.data().status()).isEqualTo(com.dis.common.enums.QueryStatus.ERROR);
        assertThat(response.data().error()).contains("BOOM");
    }

    // ── parameter deserialization ─────────────────────────────────────────────

    @Test
    @DisplayName("route() passes all parameters from IntentResult to tool.execute()")
    void route_passesParameters() throws Exception {
        var params = Map.<String, Object>of("connectionId", "pg_main", "sql", "SELECT * FROM orders");
        var intentResult = new IntentResult("execute_query", params, 0.9);
        when(mockRegistry.findByName("execute_query")).thenReturn(Optional.of(mockTool));
        when(mockTool.execute(any(), any())).thenReturn(
                new com.dis.common.model.ToolResult(true, "execute_query", null, "ok", null, Map.of())
        );

        router.route(intentResult, mockProfile);

        // Verify execute was called with params containing connectionId
        verify(mockTool).execute(
                argThat(p -> p != null && p.toString().contains("orders")),
                any()
        );
    }

    // ── null safety ───────────────────────────────────────────────────────────

    @Test
    @DisplayName("route(null intent) throws IllegalArgumentException")
    void route_nullIntent_throws() {
        assertThatThrownBy(() -> router.route(null, mockProfile))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("route(null profile) throws IllegalArgumentException")
    void route_nullProfile_throws() {
        assertThatThrownBy(() -> router.route(
                new IntentResult("execute_query", Map.of(), 0.8), null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    // ── low confidence ────────────────────────────────────────────────────────

    @Test
    @DisplayName("route() with confidence < threshold returns clarification request")
    void route_lowConfidence_requestsClarification() {
        var intentResult = new IntentResult("execute_query", Map.of(), 0.2);  // very low
        when(mockRegistry.findByName("execute_query")).thenReturn(Optional.of(mockTool));

        var response = router.route(intentResult, mockProfile);

        assertThat(response.needsClarification()).isTrue();
    }
}
