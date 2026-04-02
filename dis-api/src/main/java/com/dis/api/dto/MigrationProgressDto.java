package com.dis.api.dto;

import com.dis.common.enums.MigrationStatus;

/**
 * Live progress snapshot for migration polling and SSE events.
 *
 * @param jobId              Migration job identifier.
 * @param status             Current lifecycle status.
 * @param percentComplete    Approximate completion [0.0, 100.0].
 * @param currentTable       Table currently being migrated; {@code null} when idle.
 * @param completedTables    Number of tables fully processed.
 * @param totalTables        Total tables in scope.
 * @param rowsDone           Cumulative rows transferred so far.
 * @param elapsedMs          Elapsed time since job start.
 * @param errors             Accumulated error messages; empty on success.
 */
public record MigrationProgressDto(
    String          jobId,
    MigrationStatus status,
    double          percentComplete,
    String          currentTable,
    int             completedTables,
    int             totalTables,
    long            rowsDone,
    long            elapsedMs,
    java.util.List<String> errors
) {}
