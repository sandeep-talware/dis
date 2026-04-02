package com.dis.common.enums;

/**
 * Lifecycle status of a cross-database migration job.
 *
 * <p>State machine:
 * <pre>
 *   PENDING → RUNNING → COMPLETED
 *                     → FAILED → ROLLED_BACK
 * </pre>
 *
 * @since 1.0.0
 */
public enum MigrationStatus {

    /**
     * The job has been created and is waiting to start.
     */
    PENDING,

    /**
     * The migration pipeline is actively executing
     * (schema extract, DDL translate, data transfer, or validation stage).
     */
    RUNNING,

    /**
     * All tables were successfully migrated and the validator confirmed
     * row-count parity between source and target.
     */
    COMPLETED,

    /**
     * The migration failed at one of the pipeline stages.
     * The {@code errorLog} field on {@code MigrationJob} contains details.
     */
    FAILED,

    /**
     * The migration failed and a best-effort rollback of target DDL/data
     * was performed.  The target schema may have been partially cleaned up.
     */
    ROLLED_BACK
}
