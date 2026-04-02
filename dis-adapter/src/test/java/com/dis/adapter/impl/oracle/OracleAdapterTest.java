package com.dis.adapter.impl.oracle;

import com.dis.adapter.strategy.DatabaseAdapter;
import com.dis.common.enums.DatabaseType;
import com.dis.common.model.ConnectionProfile;
import com.dis.common.model.QueryResult;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.*;

import javax.sql.*;
import java.sql.*;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Unit tests for OracleAdapter.
 *
 * Strategy: inject a mock DataSource so no real Oracle instance is needed.
 * Tests verify:
 *   - testConnection() calls isValid(timeout) and returns latency
 *   - executeQuery() maps ResultSet columns → QueryResult rows
 *   - listSchemas() queries ALL_USERS / DBA_USERS or fallback
 *   - listTables() queries ALL_OBJECTS with OBJECT_TYPE filter
 *   - describeTable() queries ALL_TAB_COLUMNS
 *   - explainQuery() prepends EXPLAIN PLAN FOR, SELECT * FROM TABLE(DBMS_XPLAN.DISPLAY)
 */
@DisplayName("OracleAdapter — unit tests")
class OracleAdapterTest {

    @Mock DataSource        mockDataSource;
    @Mock Connection        mockConn;
    @Mock PreparedStatement mockPs;
    @Mock Statement         mockStmt;
    @Mock ResultSet         mockRs;
    @Mock ResultSetMetaData mockMeta;

    OracleAdapter adapter;

    @BeforeEach
    void setUp() throws SQLException {
        MockitoAnnotations.openMocks(this);
        when(mockDataSource.getConnection()).thenReturn(mockConn);
        when(mockConn.prepareStatement(anyString())).thenReturn(mockPs);
        when(mockConn.createStatement()).thenReturn(mockStmt);
        when(mockPs.executeQuery()).thenReturn(mockRs);
        when(mockStmt.executeQuery(anyString())).thenReturn(mockRs);
        when(mockRs.getMetaData()).thenReturn(mockMeta);

        adapter = new OracleAdapter(mockDataSource);
    }

    // ── testConnection ────────────────────────────────────────────────────────

    @Test
    @DisplayName("testConnection() returns success when connection is valid")
    void testConnection_success() throws SQLException {
        when(mockConn.isValid(anyInt())).thenReturn(true);

        var result = adapter.testConnection();

        assertThat(result.success()).isTrue();
        assertThat(result.responseTimeMs()).isGreaterThanOrEqualTo(0);
        verify(mockConn).isValid(anyInt());
    }

    @Test
    @DisplayName("testConnection() returns failure when isValid returns false")
    void testConnection_failure_invalidConnection() throws SQLException {
        when(mockConn.isValid(anyInt())).thenReturn(false);

        var result = adapter.testConnection();

        assertThat(result.success()).isFalse();
        assertThat(result.message()).isNotBlank();
    }

    @Test
    @DisplayName("testConnection() wraps SQLException in connection failure result")
    void testConnection_failure_sqlException() throws SQLException {
        when(mockDataSource.getConnection()).thenThrow(new SQLException("ORA-12541: TNS no listener"));

        var result = adapter.testConnection();

        assertThat(result.success()).isFalse();
        assertThat(result.message()).contains("ORA-12541");
    }

    // ── executeQuery ──────────────────────────────────────────────────────────

    @Test
    @DisplayName("executeQuery() maps single-row ResultSet to QueryResult")
    void executeQuery_singleRow() throws SQLException {
        when(mockMeta.getColumnCount()).thenReturn(2);
        when(mockMeta.getColumnLabel(1)).thenReturn("EMPLOYEE_ID");
        when(mockMeta.getColumnLabel(2)).thenReturn("EMPLOYEE_NAME");
        when(mockRs.next()).thenReturn(true, false);
        when(mockRs.getObject(1)).thenReturn(42);
        when(mockRs.getObject(2)).thenReturn("Alice");

        QueryResult result = adapter.executeQuery("SELECT employee_id, employee_name FROM employees");

        assertThat(result.columns()).containsExactly("EMPLOYEE_ID", "EMPLOYEE_NAME");
        assertThat(result.rows()).hasSize(1);
        assertThat(result.rows().get(0)).containsEntry("EMPLOYEE_ID", 42)
                                       .containsEntry("EMPLOYEE_NAME", "Alice");
        assertThat(result.executionTimeMs()).isGreaterThanOrEqualTo(0);
    }

    @Test
    @DisplayName("executeQuery() returns empty rows for zero-row ResultSet")
    void executeQuery_emptyResult() throws SQLException {
        when(mockMeta.getColumnCount()).thenReturn(1);
        when(mockMeta.getColumnLabel(1)).thenReturn("ID");
        when(mockRs.next()).thenReturn(false);

        QueryResult result = adapter.executeQuery("SELECT id FROM empty_table WHERE 1=0");

        assertThat(result.rows()).isEmpty();
        assertThat(result.columns()).containsExactly("ID");
    }

    @Test
    @DisplayName("executeQuery() propagates SQL error as QueryException")
    void executeQuery_sqlError() throws SQLException {
        when(mockPs.executeQuery()).thenThrow(new SQLException("ORA-00942: table or view does not exist"));

        assertThatThrownBy(() -> adapter.executeQuery("SELECT * FROM nonexistent"))
                .hasMessageContaining("ORA-00942");
    }

    // ── listSchemas ───────────────────────────────────────────────────────────

    @Test
    @DisplayName("listSchemas() returns schema names from Oracle catalog")
    void listSchemas_returnsSchemas() throws SQLException {
        when(mockRs.next()).thenReturn(true, true, false);
        when(mockRs.getString(1)).thenReturn("SCOTT", "HR");

        List<String> schemas = adapter.listSchemas();

        assertThat(schemas).containsExactlyInAnyOrder("SCOTT", "HR");
    }

    // ── listTables ────────────────────────────────────────────────────────────

    @Test
    @DisplayName("listTables() returns tables for a given schema")
    void listTables_bySchema() throws SQLException {
        when(mockRs.next()).thenReturn(true, true, false);
        when(mockRs.getString("OBJECT_NAME")).thenReturn("EMPLOYEES", "DEPARTMENTS");
        when(mockRs.getString("OBJECT_TYPE")).thenReturn("TABLE", "TABLE");

        var tables = adapter.listTables("HR");

        assertThat(tables).extracting("name").containsExactlyInAnyOrder("EMPLOYEES", "DEPARTMENTS");
    }

    // ── describeTable ─────────────────────────────────────────────────────────

    @Test
    @DisplayName("describeTable() returns column definitions from ALL_TAB_COLUMNS")
    void describeTable_returnsColumns() throws SQLException {
        when(mockRs.next()).thenReturn(true, false);
        when(mockRs.getString("COLUMN_NAME")).thenReturn("EMPLOYEE_ID");
        when(mockRs.getString("DATA_TYPE")).thenReturn("NUMBER");
        when(mockRs.getString("NULLABLE")).thenReturn("N");
        when(mockRs.getInt("COLUMN_ID")).thenReturn(1);

        var columns = adapter.describeTable("HR", "EMPLOYEES");

        assertThat(columns).hasSize(1);
        assertThat(columns.get(0).columnName()).isEqualTo("EMPLOYEE_ID");
        assertThat(columns.get(0).nullable()).isFalse();
    }

    // ── explainQuery ──────────────────────────────────────────────────────────

    @Test
    @DisplayName("explainQuery() calls EXPLAIN PLAN and returns DBMS_XPLAN output")
    void explainQuery_returnsExplainPlan() throws SQLException {
        when(mockRs.next()).thenReturn(true, false);
        when(mockRs.getString(anyInt())).thenReturn("| TABLE ACCESS FULL | EMPLOYEES |");

        String plan = adapter.explainQuery("SELECT * FROM EMPLOYEES");

        assertThat(plan).contains("TABLE ACCESS");
        verify(mockStmt, atLeastOnce()).execute(argThat(s -> s.contains("EXPLAIN PLAN FOR")));
    }

    // ── DatabaseType ──────────────────────────────────────────────────────────

    @Test
    @DisplayName("getSupportedType() returns ORACLE")
    void getSupportedType_oracle() {
        assertThat(adapter.getSupportedType()).isEqualTo(DatabaseType.ORACLE);
    }
}
