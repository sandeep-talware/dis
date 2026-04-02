package com.dis.common.model;

import com.dis.common.enums.MigrationStatus;
import jakarta.persistence.*;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * JPA entity representing a cross-database migration job stored in H2.
 *
 * <p>This class is deliberately <em>mutable</em> — its status, progress counters,
 * and error log are updated as the migration pipeline advances.  Persistence is
 * managed by Spring Data JPA against the H2 embedded database; the target
 * databases are accessed only via the {@code dis-adapter} module.
 *
 * <p>Lifecycle:
 * <pre>
 *   new MigrationJob(...)   → status = PENDING
 *   engine.start(job)       → status = RUNNING
 *   pipeline completes      → status = COMPLETED
 *   pipeline fails          → status = FAILED [→ ROLLED_BACK]
 * </pre>
 *
 * @since 1.0.0
 */
@Entity
@Table(name = "migration_job")
@Getter
@Setter
@NoArgsConstructor
@ToString
public class MigrationJob {

    // ── Primary Key ─────────────────────────────────────────────────────────

    /**
     * UUID-based primary key generated at entity construction.
     * UUIDs are used instead of auto-increment integers to allow
     * client-side ID generation and safe external exposure in URLs.
     */
    @Id
    @Column(name = "id", updatable = false, nullable = false, length = 36)
    private String id;

    // ── Connection References ────────────────────────────────────────────────

    /**
     * ID of the source {@link ConnectionProfile} (the database to read from).
     * Not a JPA foreign key — profiles live in YAML files, not in H2.
     */
    @NotBlank
    @Column(name = "source_connection_id", nullable = false, length = 100)
    private String sourceConnectionId;

    /**
     * ID of the target {@link ConnectionProfile} (the database to write to).
     */
    @NotBlank
    @Column(name = "target_connection_id", nullable = false, length = 100)
    private String targetConnectionId;

    // ── Status ──────────────────────────────────────────────────────────────

    /**
     * Current lifecycle status of the migration job.
     * Updated by the migration engine as pipeline stages complete.
     */
    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private MigrationStatus status = MigrationStatus.PENDING;

    // ── Scope ───────────────────────────────────────────────────────────────

    /**
     * Ordered list of table names to migrate.
     * Stored as a JSON array in H2 via Hibernate's {@code JsonType}.
     */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "tables", columnDefinition = "TEXT")
    private List<String> tables = new ArrayList<>();

    // ── Progress Counters ───────────────────────────────────────────────────

    /**
     * Total number of tables in scope for this migration job.
     * Set when the job is started and the scope is finalised.
     */
    @Column(name = "total_tables", nullable = false)
    private int totalTables;

    /**
     * Number of tables that have been successfully migrated so far.
     * Incremented atomically by the migration engine after each table completes.
     */
    @Column(name = "migrated_tables", nullable = false)
    private int migratedTables;

    // ── Error Log ───────────────────────────────────────────────────────────

    /**
     * Accumulated error messages from all failed pipeline stages.
     * May contain multi-line content; stored as a TEXT column.
     */
    @Column(name = "error_log", columnDefinition = "TEXT")
    private String errorLog;

    // ── Timestamps ──────────────────────────────────────────────────────────

    /**
     * Instant when the job was created (not when it started running).
     * Set in the constructor and never updated.
     */
    @NotNull
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    /**
     * Instant when the migration engine began executing the pipeline.
     * {@code null} until the job transitions to {@link MigrationStatus#RUNNING}.
     */
    @Column(name = "started_at")
    private Instant startedAt;

    /**
     * Instant when the job reached a terminal state (COMPLETED, FAILED,
     * or ROLLED_BACK).  {@code null} while the job is still running.
     */
    @Column(name = "completed_at")
    private Instant completedAt;

    // ── Constructor ─────────────────────────────────────────────────────────

    /**
     * Creates a new {@code MigrationJob} in the PENDING state.
     *
     * @param sourceConnectionId source profile id
     * @param targetConnectionId target profile id
     * @param tables             list of table names to migrate
     */
    public MigrationJob(String sourceConnectionId, String targetConnectionId, List<String> tables) {
        this.id                  = UUID.randomUUID().toString();
        this.sourceConnectionId  = sourceConnectionId;
        this.targetConnectionId  = targetConnectionId;
        this.tables              = new ArrayList<>(tables != null ? tables : List.of());
        this.totalTables         = this.tables.size();
        this.migratedTables      = 0;
        this.status              = MigrationStatus.PENDING;
        this.createdAt           = Instant.now();
    }

    // ── Business Methods ────────────────────────────────────────────────────

    /**
     * Marks the job as started (RUNNING) and records the start time.
     */
    public void markStarted() {
        this.status    = MigrationStatus.RUNNING;
        this.startedAt = Instant.now();
    }

    /**
     * Marks the job as completed and records the completion time.
     */
    public void markCompleted() {
        this.status      = MigrationStatus.COMPLETED;
        this.completedAt = Instant.now();
    }

    /**
     * Marks the job as failed, appends an error message, and records
     * the completion time.
     *
     * @param error diagnostic error message to append to the error log
     */
    public void markFailed(String error) {
        this.status      = MigrationStatus.FAILED;
        this.completedAt = Instant.now();
        appendError(error);
    }

    /**
     * Marks the job as rolled back after a failure.
     *
     * @param rollbackNote description of what was rolled back
     */
    public void markRolledBack(String rollbackNote) {
        this.status = MigrationStatus.ROLLED_BACK;
        appendError(rollbackNote);
    }

    /**
     * Increments the migrated-tables counter by one.
     * Called by the migration engine after each table completes successfully.
     */
    public void incrementMigratedTables() {
        this.migratedTables++;
    }

    /**
     * Returns the migration progress as a percentage [0.0, 100.0].
     *
     * @return progress percentage; 0.0 when {@code totalTables == 0}
     */
    public double progressPercent() {
        if (totalTables == 0) return 0.0;
        return (migratedTables * 100.0) / totalTables;
    }

    /**
     * Returns {@code true} if the job has reached a terminal state.
     *
     * @return {@code true} for COMPLETED, FAILED, or ROLLED_BACK
     */
    public boolean isTerminal() {
        return status == MigrationStatus.COMPLETED
            || status == MigrationStatus.FAILED
            || status == MigrationStatus.ROLLED_BACK;
    }

    // ── Private Helpers ─────────────────────────────────────────────────────

    private void appendError(String error) {
        if (error == null || error.isBlank()) return;
        this.errorLog = (this.errorLog == null)
            ? error
            : this.errorLog + "\n" + error;
    }
}
