package com.dis.migration.engine;

import com.dis.adapter.api.DatabaseAdapter;
import com.dis.adapter.api.DatabaseAdapterFactory;
import com.dis.adapter.api.SchemaExtractor;
import com.dis.common.enums.MigrationStatus;
import com.dis.common.exception.MigrationException;
import com.dis.common.model.ConnectionProfile;
import com.dis.common.model.MigrationJob;
import com.dis.common.model.SchemaObject;
import com.dis.config.manager.ConnectionProfileManager;
import com.dis.migration.api.MigrationProgressCallback;
import com.dis.migration.api.MigrationStrategy;
import com.dis.migration.model.*;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;

/**
 * Core migration engine — implements {@link MigrationStrategy} and orchestrates
 * the full seven-stage pipeline:
 *
 * <ol>
 *   <li>Validate plan ({@link MigrationValidator})</li>
 *   <li>Resolve source/target adapters</li>
 *   <li>Extract source schema (DDL)</li>
 *   <li>Translate DDL to target dialect ({@link SchemaTranslator})</li>
 *   <li>Create schema in target (CREATE TABLE)</li>
 *   <li>Stream data in batches ({@link DataStreamer})</li>
 *   <li>Post-migration row-count validation</li>
 *   <li>Apply indexes and foreign keys</li>
 * </ol>
 *
 * <h2>Async execution</h2>
 * <p>{@link #migrate} is annotated with {@link Async} so it runs on Spring's
 * task executor, leaving the calling HTTP thread free.  The returned
 * {@link CompletableFuture} is stored in the job registry for cancellation.
 *
 * <h2>Progress persistence</h2>
 * <p>The engine writes progress to a {@link MigrationJob} entity in H2 after
 * every batch and table completion, enabling the REST API to serve live
 * progress data without a WebSocket connection.
 *
 * <h2>Rollback</h2>
 * <p>The engine tracks every table it creates in a per-job ledger.  On failure
 * (when {@code continueOnError=false}) or on explicit {@link #rollback} call,
 * it issues {@code DROP TABLE} for each created table in reverse order.
 *
 * @since 1.0.0
 */
@Service
@EnableAsync
public class MigrationEngine implements MigrationStrategy {

    private static final Logger log = LoggerFactory.getLogger(MigrationEngine.class);

    // ── Dependencies ──────────────────────────────────────────────────────────
    private final MigrationValidator       validator;
    private final SchemaTranslator         translator;
    private final DataStreamer             dataStreamer;
    private final DatabaseAdapterFactory   adapterFactory;
    private final ConnectionProfileManager profileManager;

    @PersistenceContext
    private EntityManager em;

    /**
     * Stores per-job cancellation futures so the service can cancel running jobs.
     * Key: jobId, Value: Future of the async migration task.
     */
    private final ConcurrentHashMap<String, Future<?>>        jobFutures = new ConcurrentHashMap<>();

    /**
     * Tracks tables created by each job for rollback purposes.
     * Key: jobId, Value: list of "schema.table" strings (in creation order).
     */
    private final ConcurrentHashMap<String, List<String>>     createdTables = new ConcurrentHashMap<>();

    public MigrationEngine(
        MigrationValidator       validator,
        SchemaTranslator         translator,
        DataStreamer             dataStreamer,
        DatabaseAdapterFactory   adapterFactory,
        ConnectionProfileManager profileManager
    ) {
        this.validator       = validator;
        this.translator      = translator;
        this.dataStreamer    = dataStreamer;
        this.adapterFactory  = adapterFactory;
        this.profileManager  = profileManager;
    }

    // ── MigrationStrategy Implementation ─────────────────────────────────────

    /** {@inheritDoc} */
    @Override
    public ValidationResult validate(MigrationPlan plan) {
        return validator.validate(plan);
    }

    /**
     * Executes the migration pipeline synchronously on the calling thread.
     *
     * <p>The {@link com.dis.migration.service.MigrationService} wraps this call
     * in an {@code @Async} method so the HTTP request thread is released
     * immediately after job submission.
     *
     * @param plan     validated migration plan
     * @param callback progress callback (updates H2 job record)
     * @return final {@link MigrationReport}
     */
    @Override
    public MigrationReport migrate(MigrationPlan plan, MigrationProgressCallback callback) {
        log.info("Migration started: jobId={}, src={} → tgt={}",
            plan.jobId(), plan.sourceConnectionId(), plan.targetConnectionId());

        long jobStart = System.currentTimeMillis();
        List<TableMigrationResult> tableResults = new ArrayList<>();
        List<String>               warnings     = new ArrayList<>();

        // ── Resolve profiles and adapters ──────────────────────────────────
        ConnectionProfile srcProfile;
        ConnectionProfile tgtProfile;
        DatabaseAdapter   srcAdapter;
        DatabaseAdapter   tgtAdapter;
        try {
            srcProfile = resolveProfile(plan.sourceConnectionId());
            tgtProfile = resolveProfile(plan.targetConnectionId());
            srcAdapter = adapterFactory.create(srcProfile);
            tgtAdapter = adapterFactory.create(tgtProfile);
        } catch (Exception e) {
            updateJobStatus(plan.jobId(), MigrationStatus.FAILED, e.getMessage());
            return MigrationReport.failed(plan.jobId(), tableResults,
                System.currentTimeMillis() - jobStart,
                "Failed to resolve connections: " + e.getMessage());
        }

        // ── Determine tables in scope ──────────────────────────────────────
        List<String> tablesToProcess;
        try {
            tablesToProcess = resolveTables(plan, srcAdapter);
            log.info("Tables in scope for job '{}': {}", plan.jobId(), tablesToProcess);
        } catch (Exception e) {
            updateJobStatus(plan.jobId(), MigrationStatus.FAILED, e.getMessage());
            return MigrationReport.failed(plan.jobId(), tableResults,
                System.currentTimeMillis() - jobStart,
                "Failed to resolve table list: " + e.getMessage());
        }

        updateJobStatus(plan.jobId(), MigrationStatus.RUNNING, null);
        createdTables.put(plan.jobId(), new ArrayList<>());

        // ── Process each table ─────────────────────────────────────────────
        for (String sourceTable : tablesToProcess) {
            // Check for cancellation
            Future<?> future = jobFutures.get(plan.jobId());
            if (future != null && future.isCancelled()) {
                log.info("Migration job '{}' was cancelled after table '{}'", plan.jobId(), sourceTable);
                break;
            }

            String targetTable = plan.resolveTargetTableName(sourceTable);
            long   tableStart  = System.currentTimeMillis();
            List<String> tableWarnings = new ArrayList<>();

            try {
                // ── Schema: DROP (if requested) ────────────────────────────
                if (plan.includeSchema() && plan.dropTargetFirst()) {
                    dropTableIfExists(tgtAdapter, plan.targetSchema(), targetTable);
                }

                // ── Schema: CREATE ─────────────────────────────────────────
                if (plan.includeSchema()) {
                    String createdSchema = createTableInTarget(
                        srcAdapter, tgtAdapter, plan, sourceTable, targetTable,
                        srcProfile, tgtProfile, tableWarnings
                    );
                    if (createdSchema != null) {
                        warnings.addAll(tableWarnings);
                    }
                }

                // ── Data: STREAM ───────────────────────────────────────────
                long rowsMigrated = 0L;
                if (plan.includeData()) {
                    rowsMigrated = dataStreamer.streamTable(
                        srcAdapter, tgtAdapter,
                        plan.sourceSchema(), plan.targetSchema(),
                        sourceTable, targetTable,
                        plan.batchSize(), callback
                    );
                }

                long duration = System.currentTimeMillis() - tableStart;
                TableMigrationResult result = TableMigrationResult.success(
                    sourceTable, targetTable, plan.includeSchema(), rowsMigrated, duration, tableWarnings);
                tableResults.add(result);
                callback.onTableComplete(result);
                log.info("Table '{}' → '{}' complete: {} rows in {} ms",
                    sourceTable, targetTable, rowsMigrated, duration);

            } catch (Exception e) {
                long duration = System.currentTimeMillis() - tableStart;
                log.error("Table '{}' failed: {}", sourceTable, e.getMessage(), e);
                TableMigrationResult failResult = TableMigrationResult.failure(
                    sourceTable, targetTable, e.getMessage(), duration);
                tableResults.add(failResult);
                callback.onError(sourceTable, e);

                if (!plan.continueOnError()) {
                    // Abort and rollback
                    rollback(plan.jobId(), tgtAdapter, plan.targetSchema());
                    updateJobStatus(plan.jobId(), MigrationStatus.ROLLED_BACK, e.getMessage());
                    return MigrationReport.failed(plan.jobId(), tableResults,
                        System.currentTimeMillis() - jobStart,
                        "Migration aborted at table '" + sourceTable + "': " + e.getMessage());
                }
            }
        }

        // ── Apply indexes and FKs after all data is loaded ─────────────────
        if (plan.includeSchema()) {
            applyIndexesAndForeignKeys(srcAdapter, tgtAdapter, plan, tablesToProcess, warnings);
        }

        // ── Post-migration row count validation ────────────────────────────
        List<String> migratedTables = tableResults.stream()
            .filter(TableMigrationResult::isSuccess)
            .map(TableMigrationResult::tableName)
            .toList();
        Map<String, String> rowCountDiscrepancies = validator.validateRowCounts(plan, migratedTables);
        rowCountDiscrepancies.forEach((table, msg) -> warnings.add("Row count: " + table + " — " + msg));

        long totalDuration = System.currentTimeMillis() - jobStart;
        long totalRows = tableResults.stream().mapToLong(TableMigrationResult::rowsMigrated).sum();
        int failedCount = (int) tableResults.stream().filter(r -> !r.isSuccess()).count();

        MigrationStatus finalStatus = failedCount == 0
            ? MigrationStatus.COMPLETED
            : MigrationStatus.FAILED;

        updateJobStatus(plan.jobId(), finalStatus, failedCount > 0 ? failedCount + " table(s) failed" : null);
        callback.onJobComplete(tablesToProcess.size(), migratedTables.size(), totalRows);

        MigrationReport report = failedCount == 0
            ? MigrationReport.completed(plan.jobId(), tableResults, totalDuration, warnings)
            : MigrationReport.failed(plan.jobId(), tableResults, totalDuration,
                failedCount + " of " + tablesToProcess.size() + " table(s) failed");

        log.info("Migration complete: jobId={}, status={}, rows={}, duration={}ms",
            plan.jobId(), finalStatus, totalRows, totalDuration);
        return report;
    }

    /** {@inheritDoc} */
    @Override
    public void rollback(String jobId) {
        log.info("Rolling back migration job: {}", jobId);
        try {
            // We need the target adapter — retrieve from job metadata in H2
            MigrationJob job = em.find(MigrationJob.class, jobId);
            if (job == null) {
                log.warn("Cannot rollback — job not found: {}", jobId);
                return;
            }
            ConnectionProfile tgtProfile = resolveProfile(job.getTargetConnectionId());
            DatabaseAdapter   tgtAdapter  = adapterFactory.create(tgtProfile);
            rollback(jobId, tgtAdapter, null);
        } catch (Exception e) {
            log.error("Rollback failed for job '{}': {}", jobId, e.getMessage(), e);
        }
    }

    // ── Async Cancellation Support ─────────────────────────────────────────────

    /**
     * Registers a {@link Future} for a job to enable cancellation.
     * Called by {@link com.dis.migration.service.MigrationService}.
     *
     * @param jobId  the migration job id
     * @param future the async task future
     */
    public void registerFuture(String jobId, Future<?> future) {
        jobFutures.put(jobId, future);
    }

    /**
     * Cancels a running migration job.
     *
     * @param jobId the job to cancel
     */
    public void cancel(String jobId) {
        Future<?> future = jobFutures.remove(jobId);
        if (future != null) {
            future.cancel(true);
            updateJobStatus(jobId, MigrationStatus.FAILED, "Cancelled by user");
            log.info("Migration job '{}' cancelled.", jobId);
        }
    }

    // ── Private Pipeline Steps ─────────────────────────────────────────────────

    private List<String> resolveTables(MigrationPlan plan, DatabaseAdapter srcAdapter) {
        if (!plan.tablesToMigrate().isEmpty()) {
            return plan.tablesToMigrate();
        }
        // All tables in the source schema
        return srcAdapter.getObjects(plan.sourceSchema()).stream()
            .filter(SchemaObject::isTable)
            .map(SchemaObject::name)
            .toList();
    }

    private String createTableInTarget(
        DatabaseAdapter srcAdapter, DatabaseAdapter tgtAdapter,
        MigrationPlan plan, String sourceTable, String targetTable,
        ConnectionProfile srcProfile, ConnectionProfile tgtProfile,
        List<String> warnings
    ) {
        if (!(srcAdapter instanceof SchemaExtractor extractor)) {
            warnings.add("Source adapter does not support DDL extraction for: " + sourceTable);
            return null;
        }
        try {
            // Extract source DDL
            String sourceDdl = extractor.extractCreateTableDdl(plan.sourceSchema(), sourceTable);
            if (sourceDdl == null || sourceDdl.isBlank()) {
                warnings.add("Empty DDL extracted for table: " + sourceTable);
                return null;
            }
            // Translate if cross-database
            String targetDdl = srcProfile.type().equals(tgtProfile.type())
                ? sourceDdl
                : translator.translateCreateTable(sourceDdl, srcProfile.type(), tgtProfile.type());

            // Apply target schema override and table name mapping
            if (plan.targetSchema() != null) {
                targetDdl = targetDdl.replaceFirst(
                    "(?i)CREATE TABLE\\s+\\S+",
                    "CREATE TABLE " + plan.targetSchema() + "." + targetTable);
            }

            tgtAdapter.executeUpdate(targetDdl);
            String qualifiedTarget = (plan.targetSchema() != null
                ? plan.targetSchema() + "." : "") + targetTable;
            createdTables.computeIfAbsent(plan.jobId(), k -> new ArrayList<>()).add(qualifiedTarget);
            log.debug("Created table '{}' in target", qualifiedTarget);
            return targetDdl;
        } catch (Exception e) {
            warnings.add("DDL creation failed for '" + targetTable + "': " + e.getMessage());
            return null;
        }
    }

    private void dropTableIfExists(DatabaseAdapter adapter, String schema, String table) {
        try {
            String qualified = schema != null ? schema + "." + table : table;
            // Use IF EXISTS syntax — supported by PG and MSSQL; Oracle needs a workaround
            String dropSql = "DROP TABLE IF EXISTS " + qualified;
            try {
                adapter.executeUpdate(dropSql);
            } catch (Exception e) {
                // Oracle fallback — it doesn't support IF EXISTS
                log.debug("DROP TABLE IF EXISTS failed (trying without IF EXISTS): {}", e.getMessage());
                adapter.executeUpdate("DROP TABLE " + qualified);
            }
            log.debug("Dropped table '{}' in target", table);
        } catch (Exception e) {
            log.debug("Table '{}' did not exist in target (drop skipped): {}", table, e.getMessage());
        }
    }

    private void applyIndexesAndForeignKeys(
        DatabaseAdapter srcAdapter, DatabaseAdapter tgtAdapter,
        MigrationPlan plan, List<String> tables, List<String> warnings
    ) {
        if (!(srcAdapter instanceof SchemaExtractor extractor)) return;
        for (String table : tables) {
            String targetTable = plan.resolveTargetTableName(table);
            // Indexes
            try {
                List<String> indexDdls = extractor.extractIndexDdl(plan.sourceSchema(), table);
                for (String idx : indexDdls) {
                    try {
                        tgtAdapter.executeUpdate(idx);
                    } catch (Exception e) {
                        warnings.add("Index creation failed for '" + table + "': " + e.getMessage());
                    }
                }
            } catch (Exception e) {
                warnings.add("Could not extract indexes for '" + table + "': " + e.getMessage());
            }
            // Foreign Keys
            try {
                List<String> fkDdls = extractor.extractForeignKeyDdl(plan.sourceSchema(), table);
                for (String fk : fkDdls) {
                    try {
                        tgtAdapter.executeUpdate(fk);
                    } catch (Exception e) {
                        warnings.add("FK creation failed for '" + table + "': " + e.getMessage());
                    }
                }
            } catch (Exception e) {
                warnings.add("Could not extract FKs for '" + table + "': " + e.getMessage());
            }
        }
    }

    private void rollback(String jobId, DatabaseAdapter tgtAdapter, String targetSchema) {
        List<String> tables = createdTables.getOrDefault(jobId, Collections.emptyList());
        log.info("Rolling back {} created table(s) for job '{}'", tables.size(), jobId);
        // Reverse order to respect FK dependencies
        List<String> reversed = new ArrayList<>(tables);
        Collections.reverse(reversed);
        for (String qualifiedTable : reversed) {
            try {
                tgtAdapter.executeUpdate("DROP TABLE IF EXISTS " + qualifiedTable);
                log.debug("Rolled back table: {}", qualifiedTable);
            } catch (Exception e) {
                log.warn("Rollback DROP failed for '{}': {}", qualifiedTable, e.getMessage());
            }
        }
        createdTables.remove(jobId);
    }

    @Transactional
    private void updateJobStatus(String jobId, MigrationStatus status, String errorMsg) {
        try {
            MigrationJob job = em.find(MigrationJob.class, jobId);
            if (job == null) return;
            job.setStatus(status);
            if (status == MigrationStatus.RUNNING)   job.markStarted();
            if (status == MigrationStatus.COMPLETED) job.markCompleted();
            if (status == MigrationStatus.FAILED)    job.markFailed(errorMsg);
            if (status == MigrationStatus.ROLLED_BACK) job.markRolledBack(errorMsg);
            em.merge(job);
        } catch (Exception e) {
            log.warn("Could not update job status for '{}': {}", jobId, e.getMessage());
        }
    }

    private ConnectionProfile resolveProfile(String connectionId) {
        return profileManager.listAllProfiles().stream()
            .filter(s -> s.id().equals(connectionId))
            .findFirst()
            .map(summary -> profileManager.activateProfile("migration-engine", summary.id()))
            .orElseThrow(() -> new com.dis.common.exception.ConfigurationException(
                "Connection profile not found: " + connectionId));
    }
}
