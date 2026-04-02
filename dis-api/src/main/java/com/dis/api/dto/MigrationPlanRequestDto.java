package com.dis.api.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;

import java.util.List;
import java.util.Map;

/**
 * Request body for {@code POST /api/migration/plan} and
 * {@code POST /api/migration/start}.
 *
 * @param sourceConnectionId  Source profile ID.
 * @param targetConnectionId  Target profile ID.
 * @param tables              Explicit table list; empty = all tables.
 * @param sourceSchema        Source schema override; {@code null} = connection default.
 * @param targetSchema        Target schema override; {@code null} = connection default.
 * @param includeSchema       Whether to create DDL in target (default {@code true}).
 * @param includeData         Whether to transfer rows (default {@code true}).
 * @param dropTargetFirst     Whether to DROP existing target tables first.
 * @param batchSize           Rows per INSERT batch (default 1000).
 * @param continueOnError     Skip failing tables instead of aborting.
 * @param tableNameMapping    Optional source → target table name overrides.
 */
public record MigrationPlanRequestDto(
    @NotBlank String sourceConnectionId,
    @NotBlank String targetConnectionId,
    List<String>        tables,          // null/empty = all tables
    String              sourceSchema,
    String              targetSchema,
    boolean             includeSchema,
    boolean             includeData,
    boolean             dropTargetFirst,
    @Min(1) @Max(10000) int batchSize,
    boolean             continueOnError,
    Map<String, String> tableNameMapping
) {
    /** Compact constructor — applies sensible defaults. */
    public MigrationPlanRequestDto {
        if (batchSize <= 0) batchSize = 1000;
        if (tables == null) tables = List.of();
        if (tableNameMapping == null) tableNameMapping = Map.of();
    }
}
