package com.dis.api.controller;

import com.dis.api.handler.GlobalExceptionHandler;
import com.dis.common.enums.MigrationStatus;
import com.dis.migration.engine.MigrationEngine;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Spring MockMvc tests for MigrationController.
 *
 * Tests:
 * - POST /api/migration/start returns 202 with jobId
 * - POST /api/migration/start with invalid request returns 400
 * - GET /api/migration/{jobId}/progress returns 200 with progress
 * - GET /api/migration/{jobId}/progress for unknown job returns 404
 * - GET /api/migration/{jobId}/report returns 200 with final report
 * - POST /api/migration/{jobId}/cancel returns 200
 * - POST /api/migration/{jobId}/cancel for unknown job returns 404
 * - GET /api/migration/jobs returns 200 with job list
 */
@WebMvcTest(MigrationController.class)
@Import(GlobalExceptionHandler.class)
@DisplayName("MigrationController — MockMvc tests")
class MigrationControllerTest {

    @Autowired MockMvc      mvc;
    @Autowired ObjectMapper objectMapper;
    @MockBean  MigrationEngine migrationEngine;

    private static final String BASE = "/api/migration";

    // ── POST /api/migration/start ─────────────────────────────────────────────

    @Test
    @DisplayName("POST /migration/start returns 202 Accepted with jobId")
    void start_success_202() throws Exception {
        when(migrationEngine.startMigration(any(), any(), any(), any(),
                anyList(), anyBoolean(), anyBoolean(), anyInt(), anyBoolean()))
                .thenReturn("job-uuid-001");

        String req = objectMapper.writeValueAsString(Map.of(
                "sourceConnectionId", "pg-dev",
                "targetConnectionId", "mssql-qa",
                "tables", List.of("orders", "customers"),
                "includeSchema", true,
                "includeData", true,
                "batchSize", 500,
                "continueOnError", false
        ));

        mvc.perform(post(BASE + "/start")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(req))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.jobId").value("job-uuid-001"))
                .andExpect(jsonPath("$.status").value("RUNNING"));
    }

    @Test
    @DisplayName("POST /migration/start with missing tables returns 400")
    void start_missingTables_400() throws Exception {
        String req = objectMapper.writeValueAsString(Map.of(
                "sourceConnectionId", "pg-dev",
                "targetConnectionId", "mssql-qa"
                // tables missing
        ));

        mvc.perform(post(BASE + "/start")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(req))
                .andExpect(status().isBadRequest());
    }

    // ── GET /api/migration/{jobId}/progress ───────────────────────────────────

    @Test
    @DisplayName("GET /migration/{jobId}/progress returns 200 with progress data")
    void progress_known_200() throws Exception {
        var progress = new com.dis.migration.engine.MigrationEngine.JobStatus(
                "job-uuid-001", MigrationStatus.RUNNING, 45, "orders", 1, 2, 500, 3000L, List.of()
        );
        when(migrationEngine.getStatus("job-uuid-001")).thenReturn(Optional.of(progress));

        mvc.perform(get(BASE + "/job-uuid-001/progress"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.jobId").value("job-uuid-001"))
                .andExpect(jsonPath("$.percentComplete").value(45));
    }

    @Test
    @DisplayName("GET /migration/{jobId}/progress for unknown job returns 404")
    void progress_unknown_404() throws Exception {
        when(migrationEngine.getStatus("ghost")).thenReturn(Optional.empty());

        mvc.perform(get(BASE + "/ghost/progress"))
                .andExpect(status().isNotFound());
    }

    // ── GET /api/migration/{jobId}/report ─────────────────────────────────────

    @Test
    @DisplayName("GET /migration/{jobId}/report returns 200 with completed report")
    void report_completed_200() throws Exception {
        var jobStatus = new com.dis.migration.engine.MigrationEngine.JobStatus(
                "job-uuid-001", MigrationStatus.COMPLETED, 100, null, 2, 2, 1000, 5000L, List.of()
        );
        when(migrationEngine.getStatus("job-uuid-001")).thenReturn(Optional.of(jobStatus));

        mvc.perform(get(BASE + "/job-uuid-001/report"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.jobId").value("job-uuid-001"))
                .andExpect(jsonPath("$.status").value("COMPLETED"));
    }

    // ── POST /api/migration/{jobId}/cancel ───────────────────────────────────

    @Test
    @DisplayName("POST /migration/{jobId}/cancel returns 200")
    void cancel_known_200() throws Exception {
        var jobStatus = new com.dis.migration.engine.MigrationEngine.JobStatus(
                "job-abc", MigrationStatus.RUNNING, 30, "orders", 0, 3, 0, 2000L, List.of()
        );
        when(migrationEngine.getStatus("job-abc")).thenReturn(Optional.of(jobStatus));
        doNothing().when(migrationEngine).cancel("job-abc");

        mvc.perform(post(BASE + "/job-abc/cancel"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.jobId").value("job-abc"));
    }

    @Test
    @DisplayName("POST /migration/{jobId}/cancel for unknown job returns 404")
    void cancel_unknown_404() throws Exception {
        when(migrationEngine.getStatus("ghost")).thenReturn(Optional.empty());

        mvc.perform(post(BASE + "/ghost/cancel"))
                .andExpect(status().isNotFound());
    }

    // ── GET /api/migration/jobs ───────────────────────────────────────────────

    @Test
    @DisplayName("GET /migration/jobs returns 200 with list of all jobs")
    void listJobs_200() throws Exception {
        mvc.perform(get(BASE + "/jobs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray());
    }
}
