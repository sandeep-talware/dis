package com.dis.adapter.impl.postgresql;

import com.dis.common.enums.DatabaseType;
import com.dis.common.model.QueryResult;
import org.junit.jupiter.api.*;
import org.mockito.*;

import javax.sql.DataSource;
import java.sql.*;
import java.util.List;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Unit tests for PostgreSQLAdapter.
 * Same structural approach as OracleAdapterTest — mock JDBC DataSource.
 * Tests PostgreSQL-specific catalog queries (information_schema).
 */
@DisplayName("PostgreSQLAdapter — unit tests")
class PostgreSQLAdapterTest {

    @Mock DataSource        mockDataSource;
    @Mock Connection        mockConn;
    @Mock PreparedStatement mockPs;
    @Mock Statement         mockStmt;
    @Mock ResultSet         mockRs;
    @Mock ResultSetMetaData mockMeta;

    PostgreSQLAdapter adapter;

    @BeforeEach
    void setUp() throws SQLException {
        MockitoAnnotations.openMocks(this);
        when(mockDataSource.getConnection()).thenReturn(mockConn);
        when(mockConn.prepareStatement(anyString())).thenReturn(mockPs);
        when(mockConn.createStatement()).thenReturn(mockStmt);
        when(mockPs.executeQuery()).thenReturn(mockRs);
        when(mockStmt.executeQuery(anyString())).thenReturn(mockRs);
        when(mockRs.getMetaData()).thenReturn(mockMeta);

        adapter = new PostgreSQLAdapter(mockDataSource);
    }

    // ── testConnection ────────────────────────────────────────────────────────

    @Test
    @DisplayName("testConnection() returns success when connection is valid")
    void testConnection_success() throws SQLException {
        when(mockConn.isValid(5)).thenReturn(true);

        var result = adapter.testConnection();

        assertThat(result.success()).isTrue();
        assertThat(result.responseTimeMs()).isGreaterThanOrEqualTo(0);
    }

    @Test
    @DisplayName("testConnection() captures driver version via DatabaseMetaData")
    void testConnection_capturesDriverVersion() throws SQLException {
        DatabaseMetaData dbMeta = mock(DatabaseMetaData.class);
        when(mockConn.isValid(anyInt())).thenReturn(true);
        when(mockConn.getMetaData()).thenReturn(dbMeta);
        when(dbMeta.getDriverVersion()).thenReturn("42.7.3");

        var result = adapter.testConnection();

        assertThat(result.success()).isTrue();
        assertThat(result.driverVersion()).isEqualTo("42.7.3");
    }

    @Test
    @DisplayName("testConnection() returns failure when SQLException thrown on getConnection")
    void testConnection_connectionFailed() throws SQLException {
        when(mockDataSource.getConnection())
                .thenThrow(new SQLException("Connection refused: connect"));

        var result = adapter.testConnection();

        assertThat(result.success()).isFalse();
        assertThat(result.message()).containsIgnoringCase("refused");
    }

    // ── executeQuery ──────────────────────────────────────────────────────────

    @Test
    @DisplayName("executeQuery() correctly maps multi-row ResultSet")
    void executeQuery_multiRow() throws SQLException {
        when(mockMeta.getColumnCount()).thenReturn(2);
        when(mockMeta.getColumnLabel(1)).thenReturn("id");
        when(mockMeta.getColumnLabel(2)).thenReturn("name");
        when(mockRs.next()).thenReturn(true, true, false);
        when(mockRs.getObject(1)).thenReturn(1, 2);
        when(mockRs.getObject(2)).thenReturn("Alice", "Bob");

        QueryResult result = adapter.executeQuery("SELECT id, name FROM users");

        assertThat(result.rows()).hasSize(2);
        assertThat(result.rows().get(0)).containsEntry("name", "Alice");
        assertThat(result.rows().get(1)).containsEntry("name", "Bob");
    }

    @Test
    @DisplayName("executeQuery() handles NULL column values")
    void executeQuery_nullValues() throws SQLException {
        when(mockMeta.getColumnCount()).thenReturn(1);
        when(mockMeta.getColumnLabel(1)).thenReturn("nullable_col");
        when(mockRs.next()).thenReturn(true, false);
        when(mockRs.getObject(1)).thenReturn(null);

        QueryResult result = adapter.executeQuery("SELECT nullable_col FROM test");

        assertThat(result.rows().get(0).get("nullable_col")).isNull();
    }

    // ── listSchemas ───────────────────────────────────────────────────────────

    @Test
    @DisplayName("listSchemas() queries information_schema.schemata")
    void listSchemas_queriesInformationSchema() throws SQLException {
        when(mockRs.next()).thenReturn(true, true, false);
        when(mockRs.getString(1)).thenReturn("public", "myschema");

        List<String> schemas = adapter.listSchemas();

        assertThat(schemas).contains("public", "myschema");
        // Verify information_schema was queried
        verify(mockConn).prepareStatement(
                argThat(sql -> sql.toLowerCase().contains("information_schema")));
    }

    // ── listTables ────────────────────────────────────────────────────────────

    @Test
    @DisplayName("listTables() returns TABLE and VIEW types from information_schema.tables")
    void listTables_tablesAndViews() throws SQLException {
        when(mockRs.next()).thenReturn(true, true, false);
        when(mockRs.getString("table_name")).thenReturn("orders", "v_order_summary");
        when(mockRs.getString("table_type")).thenReturn("BASE TABLE", "VIEW");

        var objects = adapter.listTables("public");

        assertThat(objects).hasSize(2);
        assertThat(objects).extracting("name").contains("orders", "v_order_summary");
    }

    // ── describeTable ─────────────────────────────────────────────────────────

    @Test
    @DisplayName("describeTable() maps column_default, is_nullable and data_type")
    void describeTable_mapsNullability() throws SQLException {
        when(mockRs.next()).thenReturn(true, false);
        when(mockRs.getString("column_name")).thenReturn("created_at");
        when(mockRs.getString("data_type")).thenReturn("timestamp without time zone");
        when(mockRs.getString("is_nullable")).thenReturn("YES");
        when(mockRs.getString("column_default")).thenReturn("now()");
        when(mockRs.getInt("ordinal_position")).thenReturn(3);

        var cols = adapter.describeTable("public", "events");

        assertThat(cols).hasSize(1);
        assertThat(cols.get(0).nullable()).isTrue();
        assertThat(cols.get(0).defaultValue()).isEqualTo("now()");
    }

    // ── explainQuery ──────────────────────────────────────────────────────────

    @Test
    @DisplayName("explainQuery() uses EXPLAIN ANALYZE FORMAT TEXT")
    void explainQuery_usesExplainAnalyze() throws SQLException {
        when(mockRs.next()).thenReturn(true, false);
        when(mockRs.getString(1)).thenReturn("Seq Scan on users (cost=0.00..1.01 rows=1 width=36)");

        String plan = adapter.explainQuery("SELECT * FROM users WHERE id = 1");

        assertThat(plan).contains("Seq Scan");
        verify(mockPs).executeQuery();
    }

    // ── getSupportedType ──────────────────────────────────────────────────────

    @Test
    @DisplayName("getSupportedType() returns POSTGRESQL")
    void getSupportedType_postgresql() {
        assertThat(adapter.getSupportedType()).isEqualTo(DatabaseType.POSTGRESQL);
    }
}
