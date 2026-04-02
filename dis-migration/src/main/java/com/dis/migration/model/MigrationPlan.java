package com.dis.migration.model;

import com.dis.common.enums.MigrationStatus;
import jakarta.validation.constraints.*;

import java.time.Instant;
import java.util.*;

// ═══════════════════════════════════════════════════════════════════════════════
// MigrationPlan
// ═══════════════════════════════════════════════════════════════════════════════

/**
 * Immutable specification of a migration job — what to migrate, how, and with
 * what options.
 *
 * <p>Created by {@link com.dis.migration.service.MigrationService#planMigration}
 * and passed to {@link com.dis.migration.api.MigrationStrategy#validate} and
 * {@link com.dis.migration.api.MigrationStrategy#migrate}.
 *
 * <h2>Scope</h2>
 * <p>When {@code tablesToMigrate} is empty, the engine migrates every table
 * visible to the source connection user.  Specific tables can be listed to
 * create a targeted migration.
 *
 * <h2>Table name mapping</h2>
 * <p>{@code tableNameMapping} allows renaming tables in the target (e.g.
 * {@code {"LEGACY_ORDERS": "orders"}} renames the source table to lowercase).
 *
 * @param jobId               Unique job identifier (UUID, generated at plan creation).
 * @param sourceConnectionId  Source database connection profile ID.
 * @param targetConnectionId  Target database connection profile ID.
 * @param tablesToMigrate     Explicit list of table names; empty = all tables.
 * @param includeSchema       Whether to create DDL (tables, indexes, FKs) in target.
 * @param includeData         Whether to transfer row data.
 * @param dropTargetFirst     Whether to DROP existing target tables before creating.
 * @param batchSize           Rows per INSERT batch; default 1000.
 * @param continueOnError     When {@code true}, skip failing tables instead of aborting.
 * @param tableNameMapping    Optional source→target table name overrides.
 * @param sourceSchema        Source schema/owner to migrate; {@code null} = user default.
 * @param targetSchema        Target schema to create objects in; {@code null} = user default.
 * @param createdAt           When the plan was created.
 *
 * @since 1.0.0
 */
public record MigrationPlan(

    @NotBlank String jobId,
    @NotBlank String sourceConnectionId,
    @NotBlank String targetConnectionId,

    List<String>         tablesToMigrate,   // empty = all tables
    boolean              includeSchema,
    boolean              includeData,
    boolean              dropTargetFirst,

    @Min(1) @Max(100_000)
    int                  batchSize,

    boolean              continueOnError,
    Map<String, String>  tableNameMapping,  // source → target name override

    String               sourceSchema,      // nullable — connection default
    String               targetSchema,      // nullable — connection default

    @NotNull Instant     createdAt

) {

    /** Compact constructor — validates and normalises collections. */
    public MigrationPlan {
        if (jobId == null || jobId.isBlank()) throw new IllegalArgumentException("jobId must not be blank");
        if (sourceConnectionId == null || sourceConnectionId.isBlank())
            throw new IllegalArgumentException("sourceConnectionId must not be blank");
        if (targetConnectionId == null || targetConnectionId.isBlank())
            throw new IllegalArgumentException("targetConnectionId must not be blank");
        if (sourceConnectionId.equals(targetConnectionId))
            throw new IllegalArgumentException("sourceConnectionId and targetConnectionId must be different");
        if (batchSize < 1) batchSize = 1000;
        tablesToMigrate  = tablesToMigrate  != null ? Collections.unmodifiableList(tablesToMigrate)  : Collections.emptyList();
        tableNameMapping = tableNameMapping != null ? Collections.unmodifiableMap(tableNameMapping)   : Collections.emptyMap();
        createdAt        = createdAt != null ? createdAt : Instant.now();
    }

    // ── Factory ───────────────────────────────────────────────────────────────

    /** Builder-style factory for the most common full migration scenario. */
    public static MigrationPlan fullMigration(
        String jobId, String sourceId, String targetId,
        String sourceSchema, String targetSchema
    ) {
        return new MigrationPlan(
            jobId, sourceId, targetId,
            Collections.emptyList(), true, true, false,
            1000, false, Collections.emptyMap(),
            sourceSchema, targetSchema, Instant.now()
        );
    }

    /** Returns the resolved target table name (applying any name mapping). */
    public String resolveTargetTableName(String sourceTable) {
        return tableNameMapping.getOrDefault(sourceTable, sourceTable);
    }

    /** Returns {@code true} if this plan covers a specific table. */
    public boolean includesTable(String tableName) {
        return tablesToMigrate.isEmpty()
            || tablesToMigrate.contains(tableName)
            || tablesToMigrate.contains(tableName.toUpperCase())
            || tablesToMigrate.contains(tableName.toLowerCase());
    }
}
