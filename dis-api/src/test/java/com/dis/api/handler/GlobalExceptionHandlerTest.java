package com.dis.api.handler;

import com.dis.api.controller.ChatController;
import com.dis.common.exceptions.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Tests for GlobalExceptionHandler.
 *
 * Each test triggers a specific DisException subtype from a mocked controller
 * and verifies the correct HTTP status + error body shape is returned.
 *
 * Exception → HTTP status mapping:
 *   ConnectionException  → 404
 *   QueryException       → 422
 *   ConfigException      → 500 (or 400)
 *   MigrationException   → 500
 *   DisException (base)  → 500
 *   IllegalArgument      → 400
 *   MethodArgNotValid    → 400
 */
@WebMvcTest(ChatController.class)
@DisplayName("GlobalExceptionHandler — tests")
class GlobalExceptionHandlerTest {

    @Autowired MockMvc mvc;

    @MockBean com.dis.ai.engine.IntentEngine  intentEngine;
    @MockBean com.dis.ai.router.ToolRouter    toolRouter;
    @MockBean com.dis.config.profile.ProfileManager profileManager;

    private static final String QUERY_ENDPOINT = "/api/query";

    private String queryBody(String query) throws Exception {
        return """
            { "sessionId": "s1", "query": "%s", "connectionId": "c1" }
            """.formatted(query);
    }

    // ── ConnectionException → 404 ─────────────────────────────────────────────

    @Test
    @DisplayName("ConnectionException → 404 with error body")
    void connectionException_returns404() throws Exception {
        when(profileManager.getActive(anyString()))
                .thenThrow(new ConnectionException("Profile not found: ghost"));

        mvc.perform(post(QUERY_ENDPOINT)
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content(queryBody("show tables")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").exists())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("ghost")))
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.traceId").exists());
    }

    // ── QueryException → 422 ─────────────────────────────────────────────────

    @Test
    @DisplayName("QueryException → 422 with structured error body")
    void queryException_returns422() throws Exception {
        when(intentEngine.parse(anyString(), any()))
                .thenReturn(new com.dis.common.model.IntentResult("execute_query", java.util.Map.of(), 0.9));
        when(profileManager.getActive(anyString()))
                .thenReturn(java.util.Optional.of(buildProfile()));
        when(toolRouter.route(any(), any()))
                .thenThrow(new QueryException("ORA-00942: table or view does not exist"));

        mvc.perform(post(QUERY_ENDPOINT)
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content(queryBody("select from ghost_table")))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error").exists());
    }

    // ── ConfigException → 500 ────────────────────────────────────────────────

    @Test
    @DisplayName("ConfigException → 500 Internal Server Error")
    void configException_returns500() throws Exception {
        when(profileManager.getActive(anyString()))
                .thenThrow(new ConfigException("Failed to decrypt credential"));

        mvc.perform(post(QUERY_ENDPOINT)
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content(queryBody("any query")))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.message").value(
                        org.hamcrest.Matchers.containsString("decrypt")));
    }

    // ── MigrationException → 500 ──────────────────────────────────────────────

    @Test
    @DisplayName("MigrationException → 500 with migration error message")
    void migrationException_returns500() throws Exception {
        when(profileManager.getActive(anyString()))
                .thenThrow(new MigrationException("Schema extraction failed for table X"));

        mvc.perform(post(QUERY_ENDPOINT)
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content(queryBody("migrate something")))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.message").value(
                        org.hamcrest.Matchers.containsString("Schema extraction")));
    }

    // ── IllegalArgumentException → 400 ───────────────────────────────────────

    @Test
    @DisplayName("IllegalArgumentException → 400 Bad Request")
    void illegalArgument_returns400() throws Exception {
        when(profileManager.getActive(anyString()))
                .thenThrow(new IllegalArgumentException("connectionId must not be null"));

        mvc.perform(post(QUERY_ENDPOINT)
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content(queryBody("any")))
                .andExpect(status().isBadRequest());
    }

    // ── Error response body structure ──────────────────────────────────────────

    @Test
    @DisplayName("All error responses include required fields: timestamp, status, error, message, path, traceId")
    void errorBody_hasRequiredFields() throws Exception {
        when(profileManager.getActive(anyString()))
                .thenThrow(new ConnectionException("test error"));

        mvc.perform(post(QUERY_ENDPOINT)
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content(queryBody("any")))
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.status").isNumber())
                .andExpect(jsonPath("$.error").isString())
                .andExpect(jsonPath("$.message").isString())
                .andExpect(jsonPath("$.path").isString())
                .andExpect(jsonPath("$.traceId").exists());
    }

    private com.dis.common.model.ConnectionProfile buildProfile() {
        return new com.dis.common.model.ConnectionProfile(
                "c1", "Test", "localhost", 5432, "db", "public",
                com.dis.common.enums.DatabaseType.POSTGRESQL, "u", "p", "f.yml", null);
    }
}
