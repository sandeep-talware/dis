package com.dis.tools.builtin;

import com.dis.adapter.strategy.DatabaseAdapter;
import com.dis.common.enums.ToolCategory;
import com.dis.common.model.ConnectionProfile;
import org.junit.jupiter.api.*;
import org.mockito.*;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Unit tests for TestConnectionTool.
 * Tests the tool that pings database connections.
 */
@DisplayName("TestConnectionTool — unit tests")
class MigrationToolTest {

    @Mock DatabaseAdapter   mockAdapter;
    @Mock ConnectionProfile mockProfile;

    TestConnectionTool tool;

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);
        tool = new TestConnectionTool();
    }

    @Test
    @DisplayName("execute() calls adapter.testConnection() and returns success result")
    void execute_callsTestConnection() throws Exception {
        var testResult = new com.dis.common.model.ConnectionTestResult(
                true, "Connection successful", 45L, "ojdbc11-23.4.0");
        when(mockAdapter.testConnection()).thenReturn(testResult);

        var params = new TestConnectionTool.Params("oracle-prod");
        var result = tool.execute(params, mockAdapter);

        assertThat(result.success()).isTrue();
        verify(mockAdapter).testConnection();
    }

    @Test
    @DisplayName("execute() returns failure when testConnection() reports failure")
    void execute_connectionFails_failureResult() throws Exception {
        var testResult = new com.dis.common.model.ConnectionTestResult(
                false, "ORA-12541: TNS no listener", 0L, null);
        when(mockAdapter.testConnection()).thenReturn(testResult);

        var result = tool.execute(new TestConnectionTool.Params("oracle-prod"), mockAdapter);

        assertThat(result.success()).isFalse();
        assertThat(result.error()).contains("ORA-12541");
    }

    @Test
    @DisplayName("execute() captures latency in result metadata")
    void execute_capturesLatency() throws Exception {
        var testResult = new com.dis.common.model.ConnectionTestResult(
                true, "OK", 123L, "pgjdbc-42.7.3");
        when(mockAdapter.testConnection()).thenReturn(testResult);

        var result = tool.execute(new TestConnectionTool.Params("pg-dev"), mockAdapter);

        assertThat(result.metadata()).containsKey("responseTimeMs");
        assertThat(result.metadata().get("responseTimeMs")).isEqualTo(123L);
    }

    @Test
    @DisplayName("execute() returns failure when adapter.testConnection() throws")
    void execute_adapterThrows_failureResult() throws Exception {
        when(mockAdapter.testConnection())
                .thenThrow(new RuntimeException("Cannot acquire connection from pool"));

        var result = tool.execute(new TestConnectionTool.Params("failing-conn"), mockAdapter);

        assertThat(result.success()).isFalse();
        assertThat(result.error()).contains("pool");
    }

    @Test
    @DisplayName("tool name() is 'test_connection'")
    void toolName() {
        assertThat(tool.name()).isEqualTo("test_connection");
    }

    @Test
    @DisplayName("tool category() is SCHEMA or QUERY")
    void toolCategory() {
        assertThat(tool.category()).isIn(ToolCategory.SCHEMA, ToolCategory.QUERY);
    }

    @Test
    @DisplayName("tool description() mentions connection or latency")
    void toolDescription() {
        assertThat(tool.description().toLowerCase())
                .containsAnyOf("connection", "ping", "latency", "test");
    }
}
