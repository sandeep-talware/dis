package com.dis.api.controller;

import com.dis.migration.model.MigrationProgressDTO;
import com.dis.migration.service.MigrationService;
import com.dis.common.enums.MigrationStatus;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.NotBlank;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import reactor.core.publisher.Flux;

import java.time.Duration;

/**
 * Server-Sent Events (SSE) controller for real-time migration progress streaming.
 *
 * <p>The React frontend subscribes to this endpoint using the browser's native
 * {@code EventSource} API.  The server pushes a {@link MigrationProgressDTO}
 * event every 500 ms until the job reaches a terminal state, then sends a
 * final {@code "complete"} event and closes the stream.
 *
 * <h2>Event types</h2>
 * <ul>
 *   <li>{@code progress} — periodic progress update (every 500 ms)</li>
 *   <li>{@code complete} — job reached terminal state; client should unsubscribe</li>
 *   <li>{@code error} — unrecoverable SSE error</li>
 * </ul>
 *
 * <h2>Client usage (React)</h2>
 * <pre>{@code
 * const source = new EventSource(`/api/migration/${jobId}/stream`);
 * source.addEventListener('progress', e => setProgress(JSON.parse(e.data)));
 * source.addEventListener('complete', () => { source.close(); fetchReport(); });
 * }</pre>
 *
 * @since 1.0.0
 */
@RestController
@RequestMapping("/api/migration")
@Validated
@Tag(name = "Migration", description = "Cross-database schema and data migration")
public class MigrationSseController {

    private static final Logger log = LoggerFactory.getLogger(MigrationSseController.class);

    /** How frequently to poll H2 and emit a progress event. */
    private static final Duration POLL_INTERVAL = Duration.ofMillis(500);

    /** Maximum time to keep the SSE stream open (30 minutes per job). */
    private static final Duration MAX_DURATION = Duration.ofMinutes(30);

    private final MigrationService migrationService;

    public MigrationSseController(MigrationService migrationService) {
        this.migrationService = migrationService;
    }

    /**
     * Opens a Server-Sent Events stream that emits migration progress every
     * {@value #POLL_INTERVAL} ms until the job completes.
     *
     * <p>The stream automatically closes when:
     * <ul>
     *   <li>The job reaches a terminal state (COMPLETED, FAILED, ROLLED_BACK).</li>
     *   <li>The stream has been open for more than 30 minutes.</li>
     *   <li>The client disconnects.</li>
     * </ul>
     *
     * @param jobId the migration job to track
     * @return reactive Flux of SSE events
     */
    @Operation(
        summary = "Subscribe to real-time migration progress via SSE",
        description = "Emits a 'progress' event every 500ms. Sends a final 'complete' event " +
                      "when the job finishes and closes the stream. Use EventSource in the browser."
    )
    @GetMapping(value = "/{jobId}/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<ServerSentEvent<Object>> stream(
        @Parameter(description = "Migration job ID to stream progress for")
        @PathVariable @NotBlank String jobId
    ) {
        log.info("SSE client subscribed to migration stream: {}", jobId);

        return Flux.interval(POLL_INTERVAL)
            .take(MAX_DURATION)
            .map(tick -> {
                try {
                    MigrationProgressDTO progress = migrationService.getProgress(jobId);
                    boolean terminal = isTerminal(progress.status());

                    if (terminal) {
                        // Emit terminal progress then a "complete" event
                        // (The flatMap below handles the complete event)
                        return ServerSentEvent.<Object>builder()
                            .event("progress")
                            .id(tick.toString())
                            .data(progress)
                            .build();
                    }
                    return ServerSentEvent.<Object>builder()
                        .event("progress")
                        .id(tick.toString())
                        .data(progress)
                        .build();
                } catch (Exception e) {
                    log.debug("SSE poll error for job '{}': {}", jobId, e.getMessage());
                    return ServerSentEvent.<Object>builder()
                        .event("error")
                        .data("Progress unavailable: " + e.getMessage())
                        .build();
                }
            })
            // Append a "complete" event when the job reaches terminal state
            .concatWith(Flux.defer(() -> {
                try {
                    MigrationProgressDTO finalProgress = migrationService.getProgress(jobId);
                    return Flux.just(
                        ServerSentEvent.<Object>builder()
                            .event("complete")
                            .data(finalProgress)
                            .comment("Migration job " + jobId + " reached terminal state: "
                                + finalProgress.status())
                            .build()
                    );
                } catch (Exception e) {
                    return Flux.just(
                        ServerSentEvent.<Object>builder()
                            .event("complete")
                            .data("Job completed — fetch /api/migration/" + jobId + "/report for details")
                            .build()
                    );
                }
            }))
            // Stop emitting as soon as a terminal state is detected mid-stream
            .takeUntil(sse -> {
                try {
                    if ("complete".equals(sse.event())) return true;
                    Object data = sse.data();
                    if (data instanceof MigrationProgressDTO dto) {
                        return isTerminal(dto.status());
                    }
                } catch (Exception ignored) {}
                return false;
            })
            .doOnCancel(() -> log.debug("SSE client disconnected from job: {}", jobId))
            .doOnComplete(() -> log.debug("SSE stream completed for job: {}", jobId));
    }

    private boolean isTerminal(MigrationStatus status) {
        return status == MigrationStatus.COMPLETED
            || status == MigrationStatus.FAILED
            || status == MigrationStatus.ROLLED_BACK;
    }
}
