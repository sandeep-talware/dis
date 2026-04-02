package com.dis.migration.api;

import com.dis.migration.model.TableMigrationResult;

/**
 * Callback interface for receiving real-time progress events during migration.
 *
 * <p>Implement this interface and pass it to
 * {@link MigrationStrategy#migrate(com.dis.migration.model.MigrationPlan, MigrationProgressCallback)}
 * to receive updates at the following granularity:
 * <ul>
 *   <li>Per-table start / complete events.</li>
 *   <li>Per-batch progress updates (every N rows).</li>
 *   <li>Per-table error events.</li>
 * </ul>
 *
 * <p>The default implementation in {@link com.dis.migration.engine.MigrationEngine}
 * uses this callback to update the {@link com.dis.common.model.MigrationJob}
 * entity in H2 so the REST API can serve live progress data.
 *
 * <h2>Thread safety</h2>
 * <p>Callback methods are invoked from the migration thread.  Implementations
 * must be thread-safe if they share mutable state (e.g. updating an H2 entity).
 *
 * @since 1.0.0
 */
public interface MigrationProgressCallback {

    /**
     * Called when the engine starts migrating a table.
     *
     * @param tableName     source table name
     * @param estimatedRows estimated row count (from source statistics; may be 0 if unavailable)
     */
    void onTableStart(String tableName, long estimatedRows);

    /**
     * Called after each batch of rows is committed to the target.
     *
     * @param tableName  source table name
     * @param rowsDone   cumulative rows committed for this table so far
     * @param totalRows  estimated total rows (may be 0 if unavailable)
     */
    void onBatchComplete(String tableName, long rowsDone, long totalRows);

    /**
     * Called when a table finishes — either successfully or with an error.
     *
     * @param result the table's migration outcome
     */
    void onTableComplete(TableMigrationResult result);

    /**
     * Called when an error occurs on a table.
     *
     * <p>If {@link com.dis.migration.model.MigrationPlan#continueOnError()} is
     * {@code true}, the engine will continue to the next table after calling this.
     * Otherwise the engine halts and calls {@link MigrationStrategy#rollback}.
     *
     * @param tableName source table name
     * @param error     the exception that caused the failure
     */
    void onError(String tableName, Exception error);

    /**
     * Called when the entire migration job completes (success or failure).
     *
     * @param totalTables     total tables in scope
     * @param successCount    tables migrated without error
     * @param totalRowsMigrated total rows transferred
     */
    default void onJobComplete(int totalTables, int successCount, long totalRowsMigrated) {
        // Optional hook — default no-op
    }
}
