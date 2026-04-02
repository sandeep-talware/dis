package com.dis.migration.model;

import java.util.Collections;
import java.util.List;

/**
 * Immutable result record for a single table's migration, captured by the
 * migration engine after that table's pipeline stages complete.
 *
 * @param tableName       Source table name.
 * @param targetTableName Target table name (may differ if a name mapping was applied).
 * @param schemaCreated   {@code true} if the DDL was successfully applied to the target.
 * @param rowsMigrated    Number of rows successfully transferred.
 * @param durationMs      Wall-clock time for this table in milliseconds.
 * @param error           Error message if migration failed; {@code null} on success.
 * @param warnings        Non-fatal warnings encountered during migration.
 *
 * @since 1.0.0
 */
public record TableMigrationResult(
    String       tableName,
    String       targetTableName,
    boolean      schemaCreated,
    long         rowsMigrated,
    long         durationMs,
    String       error,          // null on success
    List<String> warnings
) {

    /** Compact constructor — wraps warnings as unmodifiable. */
    public TableMigrationResult {
        warnings = (warnings != null) ? Collections.unmodifiableList(warnings) : Collections.emptyList();
    }

    // ── Factory Methods ──────────────────────────────────────────────────────

    public static TableMigrationResult success(
        String tableName, String targetTableName,
        boolean schemaCreated, long rowsMigrated, long durationMs,
        List<String> warnings
    ) {
        return new TableMigrationResult(tableName, targetTableName,
            schemaCreated, rowsMigrated, durationMs, null, warnings);
    }

    public static TableMigrationResult failure(
        String tableName, String targetTableName, String error, long durationMs
    ) {
        return new TableMigrationResult(tableName, targetTableName,
            false, 0L, durationMs, error, Collections.emptyList());
    }

    /** Returns {@code true} if this table migrated without error. */
    public boolean isSuccess() { return error == null; }
}
