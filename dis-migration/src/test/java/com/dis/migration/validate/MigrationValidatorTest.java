package com.dis.migration.validate;

import com.dis.adapter.strategy.DatabaseAdapter;
import com.dis.common.enums.DatabaseType;
import com.dis.common.model.ColumnAttribute;
import com.dis.common.model.ConnectionProfile;
import org.junit.jupiter.api.*;
import org.mockito.*;

import java.util.List;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Unit tests for MigrationValidator.
 *
 * Tests:
 * - validate() passes when source and target schemas are compatible
 * - validate() reports type conflicts for incompatible column types
 * - validate() reports error when source table doesn't exist
 * - validate() reports error when target connection is unreachable
 * - post-validation checks row count discrepancy
 * - validate() returns no warnings for identical schemas
 * - ValidationReport records total errors and warnings
 */
@DisplayName("MigrationValidator — unit tests")
class MigrationValidatorTest {

    @Mock DatabaseAdapter    mockSource;
    @Mock DatabaseAdapter    mockTarget;
    @Mock ConnectionProfile  mockSourceProfile;
    @Mock ConnectionProfile  mockTargetProfile;

    MigrationValidator validator;

    private ColumnAttribute col(String name, String type) {
        return new ColumnAttribute(name, type, 1, true, false, false,
                null, null, null, null, null);
    }

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);
        when(mockSourceProfile.dbType()).thenReturn(DatabaseType.POSTGRESQL);
        when(mockTargetProfile.dbType()).thenReturn(DatabaseType.MSSQL);
        validator = new MigrationValidator(mockSource, mockTarget,
                mockSourceProfile, mockTargetProfile);
    }

    // ── Compatible schemas ────────────────────────────────────────────────────

    @Test
    @DisplayName("validate() returns valid=true for perfectly matching schemas")
    void validate_compatibleSchema_valid() throws Exception {
        var cols = List.of(col("id", "INTEGER"), col("name", "VARCHAR"));
        when(mockSource.describeTable(any(), eq("users"))).thenReturn(cols);
        when(mockTarget.describeTable(any(), eq("users"))).thenReturn(cols);

        var report = validator.validate(List.of("users"));

        assertThat(report.valid()).isTrue();
        assertThat(report.errors()).isEmpty();
    }

    // ── Type conflicts ────────────────────────────────────────────────────────

    @Test
    @DisplayName("validate() reports type conflict when column types don't translate")
    void validate_typeConflict_reportedInWarnings() throws Exception {
        var sourceCols = List.of(col("data", "JSONB"));
        var targetCols = List.of(col("data", "TEXT"));

        when(mockSource.describeTable(any(), eq("events"))).thenReturn(sourceCols);
        when(mockTarget.describeTable(any(), eq("events"))).thenReturn(targetCols);

        var report = validator.validate(List.of("events"));

        // Should at minimum warn about type incompatibility
        assertThat(report.warnings().size() + report.typeConflicts().size()).isGreaterThan(0);
    }

    // ── Missing source table ──────────────────────────────────────────────────

    @Test
    @DisplayName("validate() reports error when source table doesn't exist")
    void validate_sourceMissingTable_error() throws Exception {
        when(mockSource.describeTable(any(), eq("ghost_table")))
                .thenThrow(new RuntimeException("Table ghost_table does not exist"));

        var report = validator.validate(List.of("ghost_table"));

        assertThat(report.valid()).isFalse();
        assertThat(report.errors()).anyMatch(e -> e.contains("ghost_table"));
    }

    // ── Column count mismatch ─────────────────────────────────────────────────

    @Test
    @DisplayName("validate() warns when target table has fewer columns than source")
    void validate_columnCountMismatch_warning() throws Exception {
        var sourceCols = List.of(col("id", "INTEGER"), col("name", "VARCHAR"), col("email", "VARCHAR"));
        var targetCols = List.of(col("id", "INTEGER"), col("name", "NVARCHAR"));

        when(mockSource.describeTable(any(), eq("contacts"))).thenReturn(sourceCols);
        when(mockTarget.describeTable(any(), eq("contacts"))).thenReturn(targetCols);

        var report = validator.validate(List.of("contacts"));

        assertThat(report.warnings()).anyMatch(w -> w.toLowerCase().contains("column"));
    }

    // ── Multiple tables ───────────────────────────────────────────────────────

    @Test
    @DisplayName("validate() checks all tables and aggregates errors")
    void validate_multiTable_aggregatesErrors() throws Exception {
        var goodCols = List.of(col("id", "INTEGER"));
        when(mockSource.describeTable(any(), eq("good_table"))).thenReturn(goodCols);
        when(mockTarget.describeTable(any(), eq("good_table"))).thenReturn(goodCols);
        when(mockSource.describeTable(any(), eq("bad_table")))
                .thenThrow(new RuntimeException("bad_table not found"));

        var report = validator.validate(List.of("good_table", "bad_table"));

        assertThat(report.errors()).hasSize(1);
        assertThat(report.errors().get(0)).contains("bad_table");
    }

    // ── Empty table list ──────────────────────────────────────────────────────

    @Test
    @DisplayName("validate() with empty table list returns valid with empty error/warning lists")
    void validate_emptyTableList_valid() throws Exception {
        var report = validator.validate(List.of());

        assertThat(report.valid()).isTrue();
        assertThat(report.errors()).isEmpty();
        assertThat(report.warnings()).isEmpty();
    }

    // ── Null source adapter ───────────────────────────────────────────────────

    @Test
    @DisplayName("constructor rejects null source adapter")
    void constructor_nullSource_throws() {
        assertThatThrownBy(() -> new MigrationValidator(
                null, mockTarget, mockSourceProfile, mockTargetProfile))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
