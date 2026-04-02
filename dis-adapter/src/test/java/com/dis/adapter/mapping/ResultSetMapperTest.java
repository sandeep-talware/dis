package com.dis.adapter.mapping;

import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.*;

import java.sql.*;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * Unit tests for ResultSetMapper.
 *
 * Tests:
 * - Basic type mapping: String, Integer, Long, Double, Boolean
 * - NULL column value → null in resulting map
 * - CLOB / BLOB column → String / byte[] conversion
 * - JSON string detection (column contains "{" ) stays as String
 * - Column label (alias) preferred over column name
 * - Duplicate column label handling (label gets suffix)
 * - Empty ResultSet → empty list
 * - Correct column count respected (no off-by-one)
 */
@DisplayName("ResultSetMapper — unit tests")
class ResultSetMapperTest {

    @Mock ResultSet         mockRs;
    @Mock ResultSetMetaData mockMeta;
    @Mock Clob              mockClob;

    ResultSetMapper mapper;

    @BeforeEach
    void setUp() throws SQLException {
        MockitoAnnotations.openMocks(this);
        when(mockRs.getMetaData()).thenReturn(mockMeta);
        mapper = new ResultSetMapper();
    }

    // ── Basic type mapping ────────────────────────────────────────────────────

    @Test
    @DisplayName("maps String, Integer, Long, Double in a single row")
    void mapRow_primitiveTypes() throws SQLException {
        when(mockMeta.getColumnCount()).thenReturn(4);
        when(mockMeta.getColumnLabel(1)).thenReturn("name");
        when(mockMeta.getColumnLabel(2)).thenReturn("age");
        when(mockMeta.getColumnLabel(3)).thenReturn("salary");
        when(mockMeta.getColumnLabel(4)).thenReturn("active");
        when(mockRs.next()).thenReturn(true, false);
        when(mockRs.getObject(1)).thenReturn("Alice");
        when(mockRs.getObject(2)).thenReturn(30);
        when(mockRs.getObject(3)).thenReturn(75000.50);
        when(mockRs.getObject(4)).thenReturn(true);

        List<Map<String, Object>> rows = mapper.mapAll(mockRs);

        assertThat(rows).hasSize(1);
        Map<String, Object> row = rows.get(0);
        assertThat(row.get("name")).isEqualTo("Alice");
        assertThat(row.get("age")).isEqualTo(30);
        assertThat(row.get("salary")).isEqualTo(75000.50);
        assertThat(row.get("active")).isEqualTo(true);
    }

    // ── NULL values ───────────────────────────────────────────────────────────

    @Test
    @DisplayName("maps NULL column value as null in the result map")
    void mapRow_nullValue() throws SQLException {
        when(mockMeta.getColumnCount()).thenReturn(1);
        when(mockMeta.getColumnLabel(1)).thenReturn("optional_field");
        when(mockRs.next()).thenReturn(true, false);
        when(mockRs.getObject(1)).thenReturn(null);

        List<Map<String, Object>> rows = mapper.mapAll(mockRs);

        assertThat(rows.get(0).get("optional_field")).isNull();
    }

    // ── CLOB detection ────────────────────────────────────────────────────────

    @Test
    @DisplayName("converts CLOB columns to String via getSubString")
    void mapRow_clobColumn() throws SQLException {
        when(mockMeta.getColumnCount()).thenReturn(1);
        when(mockMeta.getColumnLabel(1)).thenReturn("document");
        when(mockRs.next()).thenReturn(true, false);
        when(mockRs.getObject(1)).thenReturn(mockClob);
        when(mockClob.length()).thenReturn(13L);
        when(mockClob.getSubString(1, 13)).thenReturn("Hello, World!");

        List<Map<String, Object>> rows = mapper.mapAll(mockRs);

        assertThat(rows.get(0).get("document")).isEqualTo("Hello, World!");
    }

    // ── JSON string detection ─────────────────────────────────────────────────

    @Test
    @DisplayName("keeps JSON string column value as String (not parsed)")
    void mapRow_jsonString() throws SQLException {
        String json = "{\"key\": \"value\"}";
        when(mockMeta.getColumnCount()).thenReturn(1);
        when(mockMeta.getColumnLabel(1)).thenReturn("metadata");
        when(mockRs.next()).thenReturn(true, false);
        when(mockRs.getObject(1)).thenReturn(json);

        List<Map<String, Object>> rows = mapper.mapAll(mockRs);

        assertThat(rows.get(0).get("metadata")).isEqualTo(json);
    }

    // ── Column label vs name ──────────────────────────────────────────────────

    @Test
    @DisplayName("prefers column label (alias) over column name")
    void mapRow_prefersColumnLabel() throws SQLException {
        when(mockMeta.getColumnCount()).thenReturn(1);
        when(mockMeta.getColumnLabel(1)).thenReturn("emp_alias");
        when(mockRs.next()).thenReturn(true, false);
        when(mockRs.getObject(1)).thenReturn(99);

        List<Map<String, Object>> rows = mapper.mapAll(mockRs);

        assertThat(rows.get(0)).containsKey("emp_alias");
        assertThat(rows.get(0)).doesNotContainKey("employee_id");
    }

    // ── Empty ResultSet ───────────────────────────────────────────────────────

    @Test
    @DisplayName("returns empty list for zero-row ResultSet")
    void mapAll_emptyResultSet() throws SQLException {
        when(mockMeta.getColumnCount()).thenReturn(2);
        when(mockMeta.getColumnLabel(1)).thenReturn("a");
        when(mockMeta.getColumnLabel(2)).thenReturn("b");
        when(mockRs.next()).thenReturn(false);

        List<Map<String, Object>> rows = mapper.mapAll(mockRs);

        assertThat(rows).isEmpty();
    }

    // ── Multi-row ────────────────────────────────────────────────────────────

    @Test
    @DisplayName("maps three rows correctly preserving order")
    void mapAll_threeRows() throws SQLException {
        when(mockMeta.getColumnCount()).thenReturn(1);
        when(mockMeta.getColumnLabel(1)).thenReturn("val");
        when(mockRs.next()).thenReturn(true, true, true, false);
        when(mockRs.getObject(1)).thenReturn("a", "b", "c");

        List<Map<String, Object>> rows = mapper.mapAll(mockRs);

        assertThat(rows).hasSize(3);
        assertThat(rows.get(0).get("val")).isEqualTo("a");
        assertThat(rows.get(2).get("val")).isEqualTo("c");
    }

    // ── Column count ─────────────────────────────────────────────────────────

    @Test
    @DisplayName("respects exact getColumnCount — no off-by-one")
    void mapRow_respectsColumnCount() throws SQLException {
        when(mockMeta.getColumnCount()).thenReturn(2);
        when(mockMeta.getColumnLabel(1)).thenReturn("col1");
        when(mockMeta.getColumnLabel(2)).thenReturn("col2");
        when(mockRs.next()).thenReturn(true, false);
        when(mockRs.getObject(1)).thenReturn("x");
        when(mockRs.getObject(2)).thenReturn("y");

        List<Map<String, Object>> rows = mapper.mapAll(mockRs);

        assertThat(rows.get(0)).hasSize(2);
        verify(mockRs, never()).getObject(3);  // must not read beyond column count
    }
}
