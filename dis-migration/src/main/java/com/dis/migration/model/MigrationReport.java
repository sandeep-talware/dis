package com.dis.migration.model;

import com.dis.common.enums.MigrationStatus;

import java.util.Collections;
import java.util.List;

/**
 * Immutable final report produced by the migration engine when a job reaches
 * a terminal state (COMPLETED, FAILED, or ROLLED_BACK).
 *
 * <p>Returned by {@link com.dis.migration.service.MigrationService#getReport(String)}
 * and surfaced via {@code GET /api/v1/migrations/{jobId}}.
 *
 * @param jobId             The migration job identifier.
 * @param status            Terminal status of the job.
 * @param tableResults      Per-table migration outcomes.
 * @param totalTables       Number of tables in scope.
 * @param successCount      Tables migrated without errors.
 * @param failedCount       Tables that failed (error != null).
 * @param totalRowsMigrated Sum of rows transferred across all tables.
 * @param durationMs        Total wall-clock time for the job.
 * @param warnings          Accumulated non-fatal warnings.
 * @param errorSummary      Summary of failures; {@code null} on full success.
 *
 * @since 1.0.0
 */
public record MigrationReport(
    String                    jobId,
    MigrationStatus           status,
    List<TableMigrationResult> tableResults,
    int                       totalTables,
    int                       successCount,
    int                       failedCount,
    long                      totalRowsMigrated,
    long                      durationMs,
    List<String>              warnings,
    String                    errorSummary       // null on full success
) {

    /** Compact constructor — wraps lists as unmodifiable. */
    public MigrationReport {
        tableResults = tableResults != null ? Collections.unmodifiableList(tableResults) : Collections.emptyList();
        warnings     = warnings     != null ? Collections.unmodifiableList(warnings)     : Collections.emptyList();
    }

    // ── Factory Methods ──────────────────────────────────────────────────────

    public static MigrationReport completed(
        String jobId,
        List<TableMigrationResult> results,
        long durationMs,
        List<String> warnings
    ) {
        int success = (int) results.stream().filter(TableMigrationResult::isSuccess).count();
        long rows   = results.stream().mapToLong(TableMigrationResult::rowsMigrated).sum();
        return new MigrationReport(
            jobId, MigrationStatus.COMPLETED, results,
            results.size(), success, results.size() - success,
            rows, durationMs, warnings, null
        );
    }

    public static MigrationReport failed(
        String jobId,
        List<TableMigrationResult> results,
        long durationMs,
        String errorSummary
    ) {
        int success = (int) results.stream().filter(TableMigrationResult::isSuccess).count();
        long rows   = results.stream().mapToLong(TableMigrationResult::rowsMigrated).sum();
        return new MigrationReport(
            jobId, MigrationStatus.FAILED, results,
            results.size(), success, results.size() - success,
            rows, durationMs, Collections.emptyList(), errorSummary
        );
    }

    /** Returns the percentage of tables successfully migrated [0, 100]. */
    public double successRate() {
        if (totalTables == 0) return 0.0;
        return (successCount * 100.0) / totalTables;
    }

    /** Returns {@code true} if all tables were migrated without errors. */
    public boolean isFullSuccess() {
        return status == MigrationStatus.COMPLETED && failedCount == 0;
    }
}
