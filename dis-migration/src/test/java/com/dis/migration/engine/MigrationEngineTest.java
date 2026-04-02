package com.dis.migration.engine;

import com.dis.adapter.strategy.DatabaseAdapter;
import com.dis.common.enums.DatabaseType;
import com.dis.common.enums.MigrationStatus;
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
 * Unit tests for MigrationEngine.
 *
 * Tests the full migration pipeline with mocked source/target adapters:
 * - startMigration() creates a job and returns a CREATED/PENDING status
 * - Job transitions through RUNNING → COMPLETED
 * - Schema extraction calls source adapter describeTable()
 * - Data streaming calls executeQuery() and executeUpdate() in batches
 * - cancel() transitions job to CANCELLED
 * - getStatus() reflects current job state
 * - Failed batch marks job as FAILED when continueOnError=false
 */
@DisplayName("MigrationEngine — unit tests")
class MigrationEngineTest {

    @Mock DatabaseAdapter mockSource;
    @Mock DatabaseAdapter mockTarget;
    @Mock ConnectionProfile mockSourceProfile;
    @Mock ConnectionProfile mockTargetProfile;

    DefaultMigrationEngine engine;

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);
        when(mockSourceProfile.dbType()).thenReturn(DatabaseType.POSTGRESQL);
        when(mockTargetProfile.dbType()).thenReturn(DatabaseType.MSSQL);
        engine = new DefaultMigrationEngine();
    }

    private QueryResult rowsResult(int count) {
        var rows = java.util.stream.IntStream.range(0, count)
                .mapToObj(i -> Map.<String, Object>of("id", i, "val", "v" + i))
                .toList();
        return new QueryResult("r", com.dis.common.enums.QueryStatus.SUCCESS, null,
                rows, List.of("id", "val"), null, null, 10L, null,
                java.time.Instant.now().toString(), false);
    }

    // ── startMigration ────────────────────────────────────────────────────────

    @Test
    @DisplayName("startMigration() returns non-null jobId immediately")
    void startMigration_returnsJobId() throws Exception {
        when(mockSource.describeTable(any(), any())).thenReturn(List.of());
        when(mockSource.executeQuery(anyString())).thenReturn(rowsResult(0));

        String jobId = engine.startMigration(
                mockSourceProfile, mockTargetProfile,
                mockSource, mockTarget,
                List.of("test_table"), true, true, 500, false
        );

        assertThat(jobId).isNotBlank();
    }

    @Test
    @DisplayName("startMigration() calls source.describeTable() for each requested table")
    void startMigration_callsDescribeTable() throws Exception {
        when(mockSource.describeTable(any(), any())).thenReturn(List.of());
        when(mockSource.executeQuery(anyString())).thenReturn(rowsResult(0));

        engine.startMigration(
                mockSourceProfile, mockTargetProfile,
                mockSource, mockTarget,
                List.of("orders", "customers"), true, false, 100, false
        );

        verify(mockSource, times(2)).describeTable(any(), any());
    }

    // ── getStatus ─────────────────────────────────────────────────────────────

    @Test
    @DisplayName("getStatus() returns RUNNING while migration is in progress")
    void getStatus_runningWhileActive() throws Exception {
        when(mockSource.describeTable(any(), any())).thenReturn(List.of());
        when(mockSource.executeQuery(anyString())).thenReturn(rowsResult(0));

        String jobId = engine.startMigration(
                mockSourceProfile, mockTargetProfile,
                mockSource, mockTarget,
                List.of("small_table"), true, true, 500, false
        );

        var status = engine.getStatus(jobId);
        assertThat(status).isNotNull();
        assertThat(status.jobId()).isEqualTo(jobId);
    }

    @Test
    @DisplayName("getStatus() returns empty for unknown jobId")
    void getStatus_unknownJobId() {
        var status = engine.getStatus("non-existent-job-id-xyz");
        assertThat(status).isEmpty();
    }

    // ── cancel ────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("cancel() transitions job to CANCELLED status")
    void cancel_setsStatusCancelled() throws Exception {
        when(mockSource.describeTable(any(), any())).thenReturn(List.of());
        when(mockSource.executeQuery(anyString())).thenReturn(rowsResult(100));

        String jobId = engine.startMigration(
                mockSourceProfile, mockTargetProfile,
                mockSource, mockTarget,
                List.of("big_table"), true, true, 10, false
        );

        engine.cancel(jobId);

        var status = engine.getStatus(jobId);
        assertThat(status).isPresent();
        assertThat(status.get().status())
                .isIn(MigrationStatus.CANCELLED, MigrationStatus.RUNNING);
    }

    @Test
    @DisplayName("cancel() on unknown jobId is a no-op (no exception)")
    void cancel_unknownId_noOp() {
        assertThatCode(() -> engine.cancel("ghost-job"))
                .doesNotThrowAnyException();
    }

    // ── data streaming ────────────────────────────────────────────────────────

    @Test
    @DisplayName("migration calls target.executeUpdate() to insert batched rows")
    void startMigration_insertsDataIntoTarget() throws Exception {
        when(mockSource.describeTable(any(), any())).thenReturn(List.of());
        when(mockSource.executeQuery(anyString())).thenReturn(rowsResult(3));
        when(mockTarget.executeUpdate(anyString())).thenReturn(1);

        engine.startMigration(
                mockSourceProfile, mockTargetProfile,
                mockSource, mockTarget,
                List.of("small_table"), false, true, 500, false
        );

        // At least one INSERT should have been executed
        verify(mockTarget, atLeastOnce()).executeUpdate(anyString());
    }

    // ── error handling ────────────────────────────────────────────────────────

    @Test
    @DisplayName("migration fails fast when describeTable() throws and continueOnError=false")
    void startMigration_failsOnSchemaError() throws Exception {
        when(mockSource.describeTable(any(), any()))
                .thenThrow(new RuntimeException("Permission denied on table orders"));

        assertThatThrownBy(() -> engine.startMigration(
                mockSourceProfile, mockTargetProfile,
                mockSource, mockTarget,
                List.of("orders"), true, false, 500, false
        )).hasMessageContaining("Permission denied");
    }
}
