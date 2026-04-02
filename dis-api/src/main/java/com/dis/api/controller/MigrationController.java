package com.dis.api.controller;

import com.dis.api.dto.*;
import com.dis.common.exception.ConfigurationException;
import com.dis.migration.model.*;
import com.dis.migration.service.MigrationService;
import com.dis.common.model.MigrationJob;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.*;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import reactor.core.publisher.Flux;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * REST controller for the migration subsystem.
 *
 * <p>Provides endpoints for planning, starting, monitoring, and cancelling
 * cross-database migration jobs.
 *
 * @since 1.0.0
 */
@RestController
@RequestMapping("/api/migration")
@Validated
@Tag(name = "Migration", description = "Cross-database schema and data migration")
public class MigrationController {

    private static final Logger log = LoggerFactory.getLogger(MigrationController.class);

    private final MigrationService migrationService;

    public MigrationController(MigrationService migrationService) {
        this.migrationService = migrationService;
    }

    // ── Plan ─────────────────────────────────────────────────────────────────

    /**
     * Creates a migration plan without starting execution.
     *
     * <p>Returns the plan for the client to review (table count, schema context,
     * etc.) before confirming with {@code POST /api/migration/start}.
     *
     * @param request migration plan request
     * @return the created migration plan
     */
    @Operation(
        summary = "Create a migration plan for review",
        description = "Builds and validates a migration plan. Returns the plan with " +
                      "a jobId — pass it to /start to begin execution."
    )
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Migration plan created"),
        @ApiResponse(responseCode = "400", description = "Validation or planning error",
            content = @Content(schema = @Schema(implementation = ErrorResponseDto.class)))
    })
    @PostMapping("/plan")
    public ResponseEntity<Map<String, Object>> plan(
        @Valid @RequestBody MigrationPlanRequestDto request
    ) {
        MigrationPlan plan = migrationService.planMigration(
            request.sourceConnectionId(),
            request.targetConnectionId(),
            request.tables(),
            request.sourceSchema(),
            request.targetSchema()
        );
        ValidationResult validation = migrationService.validate(plan);
        return ResponseEntity.ok(Map.of(
            "plan",       plan,
            "validation", validation,
            "ready",      validation.valid()
        ));
    }

    // ── Start ─────────────────────────────────────────────────────────────────

    /**
     * Validates the plan and starts the migration asynchronously.
     *
     * <p>Returns a job ID immediately. Use {@code GET /api/migration/{jobId}/progress}
     * or subscribe to {@code GET /api/migration/{jobId}/stream} for live updates.
     *
     * @param request migration plan request
     * @return job ID and initial status
     */
    @Operation(
        summary = "Start a migration job asynchronously",
        description = "Validates the plan, creates the job, and starts it in the background. " +
                      "Returns a jobId for progress tracking."
    )
    @ApiResponses({
        @ApiResponse(responseCode = "202", description = "Migration started"),
        @ApiResponse(responseCode = "400", description = "Validation failed",
            content = @Content(schema = @Schema(implementation = ErrorResponseDto.class)))
    })
    @PostMapping("/start")
    public ResponseEntity<Map<String, Object>> start(
        @Valid @RequestBody MigrationPlanRequestDto request
    ) {
        MigrationPlan plan = migrationService.planMigration(
            request.sourceConnectionId(),
            request.targetConnectionId(),
            request.tables(),
            request.sourceSchema(),
            request.targetSchema()
        );
        String jobId = migrationService.startMigration(plan);
        log.info("Migration job started: {}", jobId);
        return ResponseEntity.accepted().body(Map.of(
            "jobId",  jobId,
            "status", "RUNNING",
            "message", "Migration started. Poll /api/migration/" + jobId + "/progress for updates."
        ));
    }

    // ── Progress ──────────────────────────────────────────────────────────────

    /**
     * Returns the current progress of a migration job.
     *
     * @param jobId the migration job ID
     * @return current progress DTO
     */
    @Operation(summary = "Get migration job progress")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Progress data"),
        @ApiResponse(responseCode = "404", description = "Job not found",
            content = @Content(schema = @Schema(implementation = ErrorResponseDto.class)))
    })
    @GetMapping("/{jobId}/progress")
    public ResponseEntity<MigrationProgressDTO> getProgress(
        @Parameter(description = "Migration job ID")
        @PathVariable @NotBlank String jobId
    ) {
        return ResponseEntity.ok(migrationService.getProgress(jobId));
    }

    // ── Report ────────────────────────────────────────────────────────────────

    /**
     * Returns the final migration report for a completed job.
     *
     * @param jobId the migration job ID
     * @return final report with per-table results
     */
    @Operation(summary = "Get the final migration report")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Migration report"),
        @ApiResponse(responseCode = "404", description = "Job not found",
            content = @Content(schema = @Schema(implementation = ErrorResponseDto.class)))
    })
    @GetMapping("/{jobId}/report")
    public ResponseEntity<MigrationReport> getReport(
        @PathVariable @NotBlank String jobId
    ) {
        return ResponseEntity.ok(migrationService.getReport(jobId));
    }

    // ── Cancel ────────────────────────────────────────────────────────────────

    /**
     * Cancels a running migration job.
     *
     * <p>If the job is not running (already terminal), this is a no-op.
     *
     * @param jobId the job to cancel
     * @return 200 with status message
     */
    @Operation(summary = "Cancel a running migration job")
    @ApiResponse(responseCode = "200", description = "Cancellation requested")
    @PostMapping("/{jobId}/cancel")
    public ResponseEntity<Map<String, String>> cancel(
        @PathVariable @NotBlank String jobId
    ) {
        migrationService.cancelMigration(jobId);
        return ResponseEntity.ok(Map.of("status", "CANCELLING", "jobId", jobId));
    }

    // ── List Jobs ─────────────────────────────────────────────────────────────

    /**
     * Lists all migration jobs from H2, ordered by creation time descending.
     *
     * @return list of all migration jobs
     */
    @Operation(summary = "List all migration jobs")
    @ApiResponse(responseCode = "200", description = "Job list")
    @GetMapping("/jobs")
    public ResponseEntity<List<MigrationJob>> listJobs() {
        return ResponseEntity.ok(migrationService.listJobs());
    }

    // ── Validate ──────────────────────────────────────────────────────────────

    /**
     * Validates a migration plan without creating a job.
     * Useful for pre-flight checks before starting a migration.
     *
     * @param request plan request
     * @return validation result with errors, warnings, and type conflicts
     */
    @Operation(summary = "Validate a migration plan without starting it")
    @ApiResponse(responseCode = "200", description = "Validation result")
    @PostMapping("/validate")
    public ResponseEntity<ValidationResult> validate(
        @Valid @RequestBody MigrationPlanRequestDto request
    ) {
        MigrationPlan plan = migrationService.planMigration(
            request.sourceConnectionId(),
            request.targetConnectionId(),
            request.tables(),
            request.sourceSchema(),
            request.targetSchema()
        );
        return ResponseEntity.ok(migrationService.validate(plan));
    }
}
