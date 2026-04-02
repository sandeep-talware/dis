package com.dis.migration.stream;

import com.dis.adapter.strategy.DatabaseAdapter;
import com.dis.common.model.QueryResult;
import org.junit.jupiter.api.*;
import org.mockito.*;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Unit tests for DataStreamer — batch streaming from source to target adapter.
 *
 * Tests:
 * - stream() fetches rows from source in batches of batchSize
 * - stream() calls insertBatch() on target for each full batch
 * - stream() processes a partial final batch (rows % batchSize != 0)
 * - stream() returns total row count matching source rows
 * - stream() stoppage on BatchInsertException when continueOnError=false
 * - stream() continues after batch failure when continueOnError=true
 * - progress callback is invoked for each batch
 */
@DisplayName("DataStreamer — unit tests")
class DataStreamerTest {

    @Mock DatabaseAdapter mockSource;
    @Mock DatabaseAdapter mockTarget;

    DataStreamer streamer;

    private QueryResult resultOf(int n) {
        var rows = java.util.stream.IntStream.range(0, n)
                .mapToObj(i -> Map.<String, Object>of("id", i, "v", "val_" + i))
                .toList();
        return new QueryResult(
                "r", com.dis.common.enums.QueryStatus.SUCCESS, null,
                rows, List.of("id", "v"), null, null, 1L, null,
                java.time.Instant.now().toString(), false
        );
    }

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);
        streamer = new DataStreamer();
    }

    // ── single batch ──────────────────────────────────────────────────────────

    @Test
    @DisplayName("stream() handles all rows fitting in a single batch")
    void stream_singleBatch() throws Exception {
        when(mockSource.executeQuery(anyString())).thenReturn(resultOf(5));
        when(mockTarget.executeUpdate(anyString())).thenReturn(1);

        long count = streamer.stream(
                mockSource, mockTarget, "test_table", null, 100, false, null);

        assertThat(count).isEqualTo(5);
        verify(mockTarget, atLeast(1)).executeUpdate(anyString());
    }

    // ── multiple batches ──────────────────────────────────────────────────────

    @Test
    @DisplayName("stream() splits 250 rows into 3 batches with batchSize=100")
    void stream_multipleBatches_splitCorrectly() throws Exception {
        when(mockSource.executeQuery(anyString())).thenReturn(resultOf(250));
        when(mockTarget.executeUpdate(anyString())).thenReturn(1);

        AtomicInteger batchCallCount = new AtomicInteger(0);

        long count = streamer.stream(
                mockSource, mockTarget, "t", null, 100, false,
                (batchNum, batchRows) -> batchCallCount.incrementAndGet());

        // 250 / 100 = 3 batches (2 full + 1 partial)
        assertThat(count).isEqualTo(250);
        assertThat(batchCallCount.get()).isEqualTo(3);
    }

    // ── empty source ──────────────────────────────────────────────────────────

    @Test
    @DisplayName("stream() returns 0 for empty source table")
    void stream_emptySource_zeroRows() throws Exception {
        when(mockSource.executeQuery(anyString())).thenReturn(resultOf(0));

        long count = streamer.stream(mockSource, mockTarget, "empty_t", null, 100, false, null);

        assertThat(count).isZero();
        verify(mockTarget, never()).executeUpdate(anyString());
    }

    // ── batch failure — continueOnError=false ─────────────────────────────────

    @Test
    @DisplayName("stream() stops on BatchInsertException when continueOnError=false")
    void stream_batchFails_continueOnErrorFalse_throws() throws Exception {
        when(mockSource.executeQuery(anyString())).thenReturn(resultOf(50));
        when(mockTarget.executeUpdate(anyString()))
                .thenThrow(new RuntimeException("Constraint violation on row insert"));

        assertThatThrownBy(() ->
                streamer.stream(mockSource, mockTarget, "fail_t", null, 10, false, null))
                .hasMessageContaining("Constraint violation");
    }

    // ── batch failure — continueOnError=true ──────────────────────────────────

    @Test
    @DisplayName("stream() continues after batch failure when continueOnError=true")
    void stream_batchFails_continueOnErrorTrue_continues() throws Exception {
        when(mockSource.executeQuery(anyString())).thenReturn(resultOf(30));
        // Fail first call, succeed rest
        when(mockTarget.executeUpdate(anyString()))
                .thenThrow(new RuntimeException("First batch fails"))
                .thenReturn(1);

        // Should not throw
        assertThatCode(() ->
                streamer.stream(mockSource, mockTarget, "t2", null, 10, true, null))
                .doesNotThrowAnyException();
    }

    // ── progress callback ─────────────────────────────────────────────────────

    @Test
    @DisplayName("progress callback receives correct batchNumber and rowCount")
    void stream_progressCallback_correctArgs() throws Exception {
        when(mockSource.executeQuery(anyString())).thenReturn(resultOf(20));
        when(mockTarget.executeUpdate(anyString())).thenReturn(1);

        var batches = new java.util.ArrayList<int[]>();
        streamer.stream(
                mockSource, mockTarget, "t3", null, 10, false,
                (batchNum, rows) -> batches.add(new int[]{batchNum, rows}));

        assertThat(batches).hasSize(2);
        assertThat(batches.get(0)[0]).isEqualTo(1);
        assertThat(batches.get(0)[1]).isEqualTo(10);
        assertThat(batches.get(1)[0]).isEqualTo(2);
        assertThat(batches.get(1)[1]).isEqualTo(10);
    }
}
