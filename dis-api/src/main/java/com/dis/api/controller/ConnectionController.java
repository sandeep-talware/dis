package com.dis.api.controller;

import com.dis.api.dto.ConnectionActivateDto;
import com.dis.api.dto.ErrorResponseDto;
import com.dis.config.manager.ConnectionProfileManager;
import com.dis.config.model.ConnectionProfileSummary;
import com.dis.config.model.ConnectionTestResult;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.*;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * REST controller for database connection profile management.
 *
 * <p>Provides endpoints for:
 * <ul>
 *   <li>Listing YAML files and profiles (credential-free summaries).</li>
 *   <li>Activating a profile for a session.</li>
 *   <li>Testing a connection's health.</li>
 *   <li>Hot-reloading profiles from disk.</li>
 * </ul>
 *
 * <p>Passwords are <strong>never</strong> included in any response — only
 * {@link ConnectionProfileSummary} records (which omit credentials) are returned.
 *
 * @since 1.0.0
 */
@RestController
@RequestMapping("/api/connections")
@Validated
@Tag(name = "Connections", description = "Database connection profile management")
public class ConnectionController {

    private final ConnectionProfileManager profileManager;

    public ConnectionController(ConnectionProfileManager profileManager) {
        this.profileManager = profileManager;
    }

    // ── Profile Files ─────────────────────────────────────────────────────────

    /**
     * Lists all YAML connection profile filenames currently indexed.
     *
     * @return sorted list of file names (e.g. {@code ["office-db.yml", "prod.yml"]})
     */
    @Operation(summary = "List available YAML connection profile files")
    @ApiResponse(responseCode = "200", description = "File list")
    @GetMapping("/files")
    public ResponseEntity<List<String>> listFiles() {
        return ResponseEntity.ok(profileManager.listAvailableFiles());
    }

    /**
     * Lists all connection profiles defined in a specific YAML file.
     * Passwords are excluded.
     *
     * @param fileName the YAML filename (e.g. {@code "office-db.yml"})
     * @return list of profile summaries in the file
     */
    @Operation(summary = "List profiles in a specific YAML file (no credentials)")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Profile list"),
        @ApiResponse(responseCode = "404", description = "File not found",
            content = @Content(schema = @Schema(implementation = ErrorResponseDto.class)))
    })
    @GetMapping("/files/{fileName}")
    public ResponseEntity<List<ConnectionProfileSummary>> listProfilesInFile(
        @Parameter(description = "YAML file name", example = "office-db.yml")
        @PathVariable @NotBlank String fileName
    ) {
        List<ConnectionProfileSummary> profiles = profileManager.listProfilesInFile(fileName);
        return ResponseEntity.ok(profiles);
    }

    // ── All Profiles ──────────────────────────────────────────────────────────

    /**
     * Lists all connection profiles across all indexed files.
     * Passwords are excluded.
     *
     * @return flat list of all profile summaries
     */
    @Operation(summary = "List all available connection profiles (no credentials)")
    @ApiResponse(responseCode = "200", description = "All profiles")
    @GetMapping
    public ResponseEntity<List<ConnectionProfileSummary>> listAllProfiles() {
        return ResponseEntity.ok(profileManager.listAllProfiles());
    }

    // ── Activation ────────────────────────────────────────────────────────────

    /**
     * Activates a connection profile for the given session.
     *
     * <p>Once activated, all subsequent queries from this session will use
     * the specified profile unless overridden per-request.
     *
     * @param request session ID and profile ID to activate
     * @return activation confirmation with profile summary
     */
    @Operation(summary = "Activate a connection profile for a session")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Profile activated"),
        @ApiResponse(responseCode = "400", description = "Invalid request",
            content = @Content(schema = @Schema(implementation = ErrorResponseDto.class))),
        @ApiResponse(responseCode = "404", description = "Profile not found",
            content = @Content(schema = @Schema(implementation = ErrorResponseDto.class)))
    })
    @PostMapping("/activate")
    public ResponseEntity<Map<String, Object>> activate(
        @Valid @RequestBody ConnectionActivateDto request
    ) {
        profileManager.activateProfile(request.sessionId(), request.profileId());
        ConnectionProfileSummary summary = profileManager.getSummary(request.profileId())
            .orElseThrow(() -> new com.dis.common.exception.ConnectionNotFoundException(request.profileId()));
        return ResponseEntity.ok(Map.of(
            "status", "activated",
            "sessionId", request.sessionId(),
            "profile", summary
        ));
    }

    /**
     * Returns the currently active connection profile for a session.
     *
     * @param sessionId the session identifier
     * @return active profile summary or 404 if none is set
     */
    @Operation(summary = "Get the active connection profile for a session")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Active profile"),
        @ApiResponse(responseCode = "404", description = "No active profile for session",
            content = @Content(schema = @Schema(implementation = ErrorResponseDto.class)))
    })
    @GetMapping("/active/{sessionId}")
    public ResponseEntity<ConnectionProfileSummary> getActive(
        @Parameter(description = "Session identifier", example = "sess-abc-123")
        @PathVariable @NotBlank String sessionId
    ) {
        return profileManager.getActiveProfile(sessionId)
            .map(ConnectionProfileSummary::from)
            .map(ResponseEntity::ok)
            .orElse(ResponseEntity.notFound().build());
    }

    // ── Connection Test ───────────────────────────────────────────────────────

    /**
     * Tests the database connection for a given profile ID.
     *
     * <p>Opens a JDBC connection, runs a heartbeat query, and returns
     * the result with latency and driver version.
     *
     * @param body map containing {@code profileId}
     * @return test result (success, latency, driver version)
     */
    @Operation(summary = "Test a connection profile's database connectivity")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Test result (check 'success' field)"),
        @ApiResponse(responseCode = "404", description = "Profile not found",
            content = @Content(schema = @Schema(implementation = ErrorResponseDto.class)))
    })
    @PostMapping("/test")
    public ResponseEntity<ConnectionTestResult> testConnection(
        @RequestBody Map<String, String> body
    ) {
        String profileId = body.get("profileId");
        if (profileId == null || profileId.isBlank()) {
            return ResponseEntity.badRequest().build();
        }
        ConnectionTestResult result = profileManager.testConnection(profileId);
        return ResponseEntity.ok(result);
    }

    // ── Hot Reload ────────────────────────────────────────────────────────────

    /**
     * Triggers an immediate reload of all YAML connection profile files from disk.
     *
     * <p>Active sessions are not disrupted — they continue using their current
     * profile reference.
     *
     * @return refresh summary
     */
    @Operation(summary = "Hot-reload all connection profile files from disk")
    @ApiResponse(responseCode = "200", description = "Profiles refreshed")
    @PostMapping("/refresh")
    public ResponseEntity<Map<String, Object>> refresh() {
        profileManager.refreshProfiles();
        return ResponseEntity.ok(Map.of(
            "status", "refreshed",
            "totalProfiles", profileManager.listAllProfiles().size(),
            "files", profileManager.listAvailableFiles()
        ));
    }
}
