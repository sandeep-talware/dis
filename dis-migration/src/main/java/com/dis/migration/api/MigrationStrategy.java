package com.dis.migration.api;

import com.dis.migration.model.MigrationPlan;
import com.dis.migration.model.MigrationReport;
import com.dis.migration.model.ValidationResult;

/**
 * Strategy interface for the migration pipeline.
 *
 * <p>Each implementation handles the full lifecycle of a migration:
 * plan validation, schema extraction and translation, data streaming,
 * post-migration validation, and rollback.
 *
 * <p>The default implementation is
 * {@link com.dis.migration.engine.MigrationEngine}, which orchestrates all
 * pipeline stages.  Alternative strategies (e.g. schema-only, data-only,
 * dry-run) can be implemented and selected at plan creation time.
 *
 * @since 1.0.0
 */
public interface MigrationStrategy {

    /**
     * Validates a migration plan before execution starts.
     *
     * <p>Checks performed:
     * <ul>
     *   <li>Source and target connections are reachable.</li>
     *   <li>Source tables exist and are readable.</li>
     *   <li>Target connection has CREATE TABLE / INSERT privileges.</li>
     *   <li>Column type conflicts between source and target dialects.</li>
     *   <li>Estimated disk space on target (advisory warning).</li>
     * </ul>
     *
     * @param plan the migration plan to validate
     * @return {@link ValidationResult} — check {@link ValidationResult#valid()}
     *         before calling {@link #migrate}
     */
    ValidationResult validate(MigrationPlan plan);

    /**
     * Executes the migration defined by the plan.
     *
     * <p>The pipeline runs synchronously on the calling thread
     * (the service layer wraps this in an async executor).
     * Progress events are emitted via {@code callback}.
     *
     * @param plan     the validated migration plan
     * @param callback progress listener; must not be {@code null}
     * @return final {@link MigrationReport}
     * @throws com.dis.common.exception.MigrationException if a fatal error occurs
     *         and {@link MigrationPlan#continueOnError()} is {@code false}
     */
    MigrationReport migrate(MigrationPlan plan, MigrationProgressCallback callback);

    /**
     * Rolls back a migration job by dropping all target tables that were
     * created during the job.
     *
     * <p>Only tables recorded in the job's creation ledger are dropped —
     * pre-existing tables in the target are never touched.
     *
     * @param jobId the migration job identifier
     * @throws com.dis.common.exception.MigrationException if the rollback fails
     */
    void rollback(String jobId);
}
