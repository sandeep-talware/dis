package com.dis.migration.model;

import com.dis.common.enums.MigrationStatus;

/**
 * Lightweight DTO for real-time progress polling via
 * {@code GET /api/v1/migrations/{jobId}/progress}.
 *
 * <p>Updated by the migration engine after every batch so the React progress
 * bar stays accurate without clients needing WebSocket connections.
 *
 * @param jobId              Job identifier.
 * @param status             Current lifecycle status.
 * @param currentTable       Table currently being migrated; {@code null} when idle.
 * @param completedTables    Number of tables fully processed.
 * @param totalTables        Total tables in scope.
 * @param currentTableRows   Rows migrated in the current table so far.
 * @param estimatedTableRows Estimated total rows for the current table.
 * @param totalRowsMigrated  Cumulative rows across all completed tables.
 * @param progressPercent    Approximate completion percentage [0.0, 100.0].
 * @param elapsedMs          Elapsed time since job start.
 * @param errorMessage       Most recent error message; {@code null} if none.
 *
 * @since 1.0.0
 */
public record MigrationProgressDTO(
    String          jobId,
    MigrationStatus status,
    String          currentTable,
    int             completedTables,
    int             totalTables,
    long            currentTableRows,
    long            estimatedTableRows,
    long            totalRowsMigrated,
    double          progressPercent,
    long            elapsedMs,
    String          errorMessage
) {
    /** Returns {@code true} if the job is still actively running. */
    public boolean isRunning() { return status == MigrationStatus.RUNNING; }

    /** Returns {@code true} if the job has reached a terminal state. */
    public boolean isTerminal() {
        return status == MigrationStatus.COMPLETED
            || status == MigrationStatus.FAILED
            || status == MigrationStatus.ROLLED_BACK;
    }
}
