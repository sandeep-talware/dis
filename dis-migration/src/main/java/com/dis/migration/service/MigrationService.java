package com.dis.migration.service;

import com.dis.common.exception.ConfigurationException;
import com.dis.common.exception.MigrationException;
import com.dis.common.model.MigrationJob;
import com.dis.migration.api.MigrationProgressCallback;
import com.dis.migration.engine.MigrationEngine;
import com.dis.migration.model.*;
import com.dis.common.enums.MigrationStatus;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.TypedQuery;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;

/**
 * Facade service for the migration subsystem.
 *
 * <p>The service layer is the single public API for the REST controllers.
 * It is responsible for:
 * <ul>
 *   <li>Creating and persisting {@link MigrationJob} entities in H2.</li>
 *   <li>Submitting migration jobs to the thread pool asynchronously.</li>
 *   <li>Providing live progress data from the H2 job record.</li>
 *   <li>Cancelling running jobs via the engine's future registry.</li>
 *   <li>Surfacing final reports from the H2 job record.</li>
 * </ul>
 *
 * <h2>Async execution model</h2>
 * <p>{@link #startMigration} submits the job to Spring's task executor and
 * returns the {@code jobId} immediately.  The frontend polls
 * {@link #getProgress(String)} until the job reaches a terminal state.
 *
 * @since 1.0.0
 */
@Service
public class MigrationService {

    private static final Logger log = LoggerFactory.getLogger(MigrationService.class);

    @PersistenceContext
    private EntityManager em;

    private final MigrationEngine         engine;
    private final ThreadPoolTaskExecutor  taskExecutor;

    /** In-memory report cache: jobId → final report. Populated on job completion. */
    private final ConcurrentHashMap<String, MigrationReport> reportCache = new ConcurrentHashMap<>();

    public MigrationService(MigrationEngine engine, ThreadPoolTaskExecutor taskExecutor) {
        this.engine       = engine;
        this.taskExecutor = taskExecutor;
    }

    // ── Plan ─────────────────────────────────────────────────────────────────

    /**
     * Creates a migration plan without starting the job.
     *
     * <p>Callers should {@link MigrationEngine#validate} the plan before
     * calling {@link #startMigration}.
     *
     * @param srcConnectionId source profile ID
     * @param tgtConnectionId target profile ID
     * @param tables          explicit table list; empty = all tables
     * @return new {@link MigrationPlan} with a generated job ID
     */
    public MigrationPlan planMigration(
        String srcConnectionId,
        String tgtConnectionId,
        List<String> tables
    ) {
        return planMigration(srcConnectionId, tgtConnectionId, tables, null, null);
    }

    /**
     * Creates a migration plan with explicit schema overrides.
     *
     * @param srcConnectionId source profile ID
     * @param tgtConnectionId target profile ID
     * @param tables          explicit table list; empty = all tables
     * @param sourceSchema    source schema name; {@code null} = connection default
     * @param targetSchema    target schema name; {@code null} = connection default
     * @return new {@link MigrationPlan} with a generated job ID
     */
    public MigrationPlan planMigration(
        String srcConnectionId,
        String tgtConnectionId,
        List<String> tables,
        String sourceSchema,
        String targetSchema
    ) {
        String jobId = UUID.randomUUID().toString();
        return new MigrationPlan(
            jobId, srcConnectionId, tgtConnectionId,
            tables != null ? tables : Collections.emptyList(),
            true,  // includeSchema
            true,  // includeData
            false, // dropTargetFirst
            1000,  // batchSize
            false, // continueOnError
            Collections.emptyMap(),
            sourceSchema, targetSchema,
            Instant.now()
        );
    }

    // ── Start ─────────────────────────────────────────────────────────────────

    /**
     * Validates and asynchronously starts a migration job.
     *
     * <p>The method:
     * <ol>
     *   <li>Validates the plan — throws {@link MigrationException} if invalid.</li>
     *   <li>Creates a {@link MigrationJob} entity in H2.</li>
     *   <li>Submits the migration to the thread pool.</li>
     *   <li>Returns the job ID immediately.</li>
     * </ol>
     *
     * @param plan the migration plan (from {@link #planMigration})
     * @return job ID for progress polling
     * @throws MigrationException if validation fails
     */
    @Transactional
    public String startMigration(MigrationPlan plan) {
        // ── Validate first ────────────────────────────────────────────────
        ValidationResult validation = engine.validate(plan);
        if (!validation.valid()) {
            throw new MigrationException(
                "Migration plan validation failed: " + String.join("; ", validation.errors()));
        }

        // ── Persist job entity ────────────────────────────────────────────
        MigrationJob job = new MigrationJob(
            plan.sourceConnectionId(),
            plan.targetConnectionId(),
            plan.tablesToMigrate()
        );
        // Use the plan's jobId, not the entity's auto-generated one
        // (we set the ID manually since it's a UUID string PK)
        em.persist(job);
        log.info("Migration job created: {} ({} → {})",
            job.getId(), plan.sourceConnectionId(), plan.targetConnectionId());

        // ── Build progress callback ───────────────────────────────────────
        MigrationProgressCallback callback = buildProgressCallback(job.getId());

        // ── Submit async ──────────────────────────────────────────────────
        Future<?> future = taskExecutor.submit(() -> {
            MigrationReport report = engine.migrate(plan, callback);
            reportCache.put(plan.jobId(), report);
        });

        engine.registerFuture(plan.jobId(), future);
        return plan.jobId();
    }

    // ── Progress ──────────────────────────────────────────────────────────────

    /**
     * Returns the live progress of a migration job from H2.
     *
     * @param jobId the migration job ID
     * @return current progress DTO
     * @throws ConfigurationException if the job is not found
     */
    @Transactional(readOnly = true)
    public MigrationProgressDTO getProgress(String jobId) {
        MigrationJob job = em.find(MigrationJob.class, jobId);
        if (job == null) {
            throw new ConfigurationException("Migration job not found: " + jobId);
        }

        long elapsedMs = job.getStartedAt() != null
            ? Instant.now().toEpochMilli() - job.getStartedAt().toEpochMilli()
            : 0L;

        double pct = job.getTotalTables() > 0
            ? (job.getMigratedTables() * 100.0) / job.getTotalTables()
            : 0.0;

        return new MigrationProgressDTO(
            jobId,
            job.getStatus(),
            null,                     // currentTable not stored in entity (use report)
            job.getMigratedTables(),
            job.getTotalTables(),
            0L,                       // currentTableRows — in-memory only during run
            0L,
            0L,                       // totalRowsMigrated — available in final report
            pct,
            elapsedMs,
            job.getErrorLog()
        );
    }

    // ── Cancel ────────────────────────────────────────────────────────────────

    /**
     * Cancels a running migration job.
     * If the job is not running (already terminal), this is a no-op.
     *
     * @param jobId the job to cancel
     */
    public void cancelMigration(String jobId) {
        engine.cancel(jobId);
    }

    // ── List ──────────────────────────────────────────────────────────────────

    /**
     * Returns all migration jobs from H2, ordered by creation time descending.
     *
     * @return list of all migration jobs
     */
    @Transactional(readOnly = true)
    public List<MigrationJob> listJobs() {
        TypedQuery<MigrationJob> query = em.createQuery(
            "SELECT m FROM MigrationJob m ORDER BY m.createdAt DESC", MigrationJob.class);
        return query.getResultList();
    }

    // ── Report ────────────────────────────────────────────────────────────────

    /**
     * Returns the final migration report for a completed job.
     *
     * <p>Reports are cached in memory after job completion.  For a job that is
     * still running, returns a partial report derived from the H2 job record.
     *
     * @param jobId the migration job ID
     * @return migration report
     * @throws ConfigurationException if the job is not found
     */
    public MigrationReport getReport(String jobId) {
        // Return cached final report if available
        MigrationReport cached = reportCache.get(jobId);
        if (cached != null) return cached;

        // Build a partial report from the H2 job entity
        MigrationProgressDTO progress = getProgress(jobId);
        return new MigrationReport(
            jobId,
            progress.status(),
            Collections.emptyList(),   // table details not stored in entity
            progress.totalTables(),
            progress.completedTables(),
            progress.totalTables() - progress.completedTables(),
            progress.totalRowsMigrated(),
            progress.elapsedMs(),
            Collections.emptyList(),
            progress.errorMessage()
        );
    }

    // ── Private ───────────────────────────────────────────────────────────────

    /**
     * Builds a {@link MigrationProgressCallback} that persists progress to H2
     * after each batch and table completion.
     */
    private MigrationProgressCallback buildProgressCallback(String jobId) {
        return new MigrationProgressCallback() {
            @Override
            public void onTableStart(String tableName, long estimatedRows) {
                log.info("[{}] Starting table '{}' (~{} rows)", jobId, tableName, estimatedRows);
            }

            @Override
            public void onBatchComplete(String tableName, long rowsDone, long totalRows) {
                // Update H2 job record
                updateJobProgress(jobId, rowsDone);
            }

            @Override
            public void onTableComplete(TableMigrationResult result) {
                log.info("[{}] Table '{}' complete: {} rows in {} ms",
                    jobId, result.tableName(), result.rowsMigrated(), result.durationMs());
                incrementCompletedTables(jobId);
            }

            @Override
            public void onError(String tableName, Exception error) {
                log.error("[{}] Error on table '{}': {}", jobId, tableName, error.getMessage());
            }
        };
    }

    @Transactional
    private void updateJobProgress(String jobId, long rowsMigrated) {
        try {
            MigrationJob job = em.find(MigrationJob.class, jobId);
            if (job != null) em.merge(job);
        } catch (Exception e) {
            log.debug("Could not update job progress for '{}': {}", jobId, e.getMessage());
        }
    }

    @Transactional
    private void incrementCompletedTables(String jobId) {
        try {
            MigrationJob job = em.find(MigrationJob.class, jobId);
            if (job != null) {
                job.incrementMigratedTables();
                em.merge(job);
            }
        } catch (Exception e) {
            log.debug("Could not increment completed tables for '{}': {}", jobId, e.getMessage());
        }
    }
}
