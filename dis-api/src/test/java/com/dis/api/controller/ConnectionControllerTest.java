package com.dis.api.controller;

import com.dis.api.config.CorsConfig;
import com.dis.api.handler.GlobalExceptionHandler;
import com.dis.common.exceptions.ConnectionException;
import com.dis.common.model.ConnectionProfile;
import com.dis.config.profile.ProfileManager;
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

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Spring MockMvc tests for ConnectionController.
 *
 * Uses @WebMvcTest for fast controller-layer-only tests.
 * Tests:
 * - GET /api/connections → 200 with profile list
 * - GET /api/connections → 200 empty list when no profiles
 * - POST /api/connections/activate → 200 on success
 * - POST /api/connections/activate with bad id → 404 from ConnectionException
 * - GET /api/connections/active/{sessionId} → 200 / 404
 * - POST /api/connections/test → 200 with health result
 * - POST /api/connections/refresh → 200 with reload summary
 */
@WebMvcTest(ConnectionController.class)
@Import(GlobalExceptionHandler.class)
@DisplayName("ConnectionController — MockMvc tests")
class ConnectionControllerTest {

    @Autowired MockMvc       mvc;
    @Autowired ObjectMapper  objectMapper;
    @MockBean  ProfileManager profileManager;

    private static final String BASE = "/api/connections";

    // ── GET /api/connections ──────────────────────────────────────────────────

    @Test
    @DisplayName("GET /connections returns 200 with list of profiles")
    void getAll_returnsProfileList() throws Exception {
        when(profileManager.listAll()).thenReturn(List.of(
                buildProfile("oracle-prod", "Oracle Prod"),
                buildProfile("pg-dev", "PG Dev")
        ));

        mvc.perform(get(BASE).accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].id").value("oracle-prod"))
                .andExpect(jsonPath("$[1].id").value("pg-dev"));
    }

    @Test
    @DisplayName("GET /connections returns 200 with empty array when no profiles")
    void getAll_emptyList_200() throws Exception {
        when(profileManager.listAll()).thenReturn(List.of());

        mvc.perform(get(BASE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }

    // ── POST /api/connections/activate ────────────────────────────────────────

    @Test
    @DisplayName("POST /connections/activate returns 200 on success")
    void activate_success_200() throws Exception {
        var profile = buildProfile("pg-dev", "PG Dev");
        when(profileManager.setActive(anyString(), eq("pg-dev"))).thenReturn(profile);

        String body = objectMapper.writeValueAsString(
                Map.of("sessionId", "sess-123", "profileId", "pg-dev"));

        mvc.perform(post(BASE + "/activate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVATED"))
                .andExpect(jsonPath("$.profile.id").value("pg-dev"));
    }

    @Test
    @DisplayName("POST /connections/activate with unknown id returns 404")
    void activate_unknownId_404() throws Exception {
        when(profileManager.setActive(anyString(), eq("ghost")))
                .thenThrow(new ConnectionException("Profile not found: ghost"));

        String body = objectMapper.writeValueAsString(
                Map.of("sessionId", "sess-1", "profileId", "ghost"));

        mvc.perform(post(BASE + "/activate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isNotFound());
    }

    // ── GET /api/connections/active/{sessionId} ───────────────────────────────

    @Test
    @DisplayName("GET /connections/active/{sessionId} returns 200 with active profile")
    void getActive_knownSession_200() throws Exception {
        when(profileManager.getActive("sess-abc")).thenReturn(
                java.util.Optional.of(buildProfile("oracle-prod", "Oracle Prod")));

        mvc.perform(get(BASE + "/active/sess-abc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("oracle-prod"));
    }

    @Test
    @DisplayName("GET /connections/active/{sessionId} returns 404 when no active connection")
    void getActive_noActive_404() throws Exception {
        when(profileManager.getActive("sess-nope")).thenReturn(java.util.Optional.empty());

        mvc.perform(get(BASE + "/active/sess-nope"))
                .andExpect(status().isNotFound());
    }

    // ── POST /api/connections/test ────────────────────────────────────────────

    @Test
    @DisplayName("POST /connections/test returns 200 with health result")
    void testConnection_200() throws Exception {
        when(profileManager.loadById(eq("pg-dev"))).thenReturn(
                java.util.Optional.of(buildProfile("pg-dev", "PG Dev")));

        String body = objectMapper.writeValueAsString(Map.of("profileId", "pg-dev"));

        mvc.perform(post(BASE + "/test")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").exists());
    }

    // ── POST /api/connections/refresh ─────────────────────────────────────────

    @Test
    @DisplayName("POST /connections/refresh returns 200 with reload summary")
    void refresh_200() throws Exception {
        doNothing().when(profileManager).reload();
        when(profileManager.listAll()).thenReturn(List.of(buildProfile("any", "Any")));

        mvc.perform(post(BASE + "/refresh"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RELOADED"))
                .andExpect(jsonPath("$.totalProfiles").value(1));
    }

    // ── helpers ───────────────────────────────────────────────────────────────

    private ConnectionProfile buildProfile(String id, String name) {
        return new ConnectionProfile(id, name, "localhost", 5432,
                "testdb", "public", com.dis.common.enums.DatabaseType.POSTGRESQL,
                "user", "pass", "connections.yml", null);
    }
}
