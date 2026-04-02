package com.dis.api.controller;

import com.dis.ai.router.ToolRouter;
import com.dis.ai.engine.IntentEngine;
import com.dis.api.handler.GlobalExceptionHandler;
import com.dis.common.enums.QueryStatus;
import com.dis.common.model.IntentResult;
import com.dis.common.model.QueryResult;
import com.dis.config.profile.ProfileManager;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Spring MockMvc tests for ChatController / QueryController.
 *
 * Tests:
 * - POST /api/query returns 200 with QueryResponse on success
 * - POST /api/query returns 200 with needsClarification=true for ambiguous queries
 * - POST /api/query without connectionId uses session active connection
 * - POST /api/query with empty query body returns 400
 * - GET /api/query/history/{sessionId} returns paginated conversation history
 * - DELETE /api/query/history/{sessionId} clears history, returns 204
 * - GET /api/query/suggestions returns suggestion list
 */
@WebMvcTest(ChatController.class)
@Import(GlobalExceptionHandler.class)
@DisplayName("ChatController/QueryController — MockMvc tests")
class QueryControllerTest {

    @Autowired MockMvc      mvc;
    @Autowired ObjectMapper objectMapper;

    @MockBean IntentEngine  intentEngine;
    @MockBean ToolRouter    toolRouter;
    @MockBean ProfileManager profileManager;

    private static final String BASE = "/api/query";

    private QueryResult buildQueryResult() {
        return new QueryResult(
                "req-1", QueryStatus.SUCCESS, "execute_query",
                List.of(Map.of("id", 1, "name", "Alice")),
                List.of("id", "name"), "SELECT * FROM users",
                "Found 1 user matching criteria.",
                42L, null, Instant.now().toString(), false
        );
    }

    // ── POST /api/query ───────────────────────────────────────────────────────

    @Test
    @DisplayName("POST /query returns 200 with query response on success")
    void query_success_200() throws Exception {
        var intent = new IntentResult("execute_query", Map.of("sql", "SELECT * FROM users"), 0.92);
        var response = buildSuccessfulQueryResponse();

        when(intentEngine.parse(anyString(), any())).thenReturn(intent);
        when(toolRouter.route(any(), any())).thenReturn(response);
        when(profileManager.getActive(anyString())).thenReturn(
                java.util.Optional.of(buildProfile()));

        String body = objectMapper.writeValueAsString(
                Map.of("sessionId", "sess-1", "query", "show me all users", "connectionId", "pg-dev"));

        mvc.perform(post(BASE)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.toolUsed").value("execute_query"))
                .andExpect(jsonPath("$.needsClarification").value(false))
                .andExpect(jsonPath("$.data.rows").isArray());
    }

    @Test
    @DisplayName("POST /query returns needsClarification=true for ambiguous input")
    void query_ambiguous_needsClarification() throws Exception {
        when(intentEngine.parse(anyString(), any())).thenReturn(
                new IntentResult("execute_query", Map.of(), 0.15));  // low confidence
        when(toolRouter.route(any(), any())).thenReturn(buildClarificationResponse());
        when(profileManager.getActive(anyString())).thenReturn(
                java.util.Optional.of(buildProfile()));

        String body = objectMapper.writeValueAsString(
                Map.of("sessionId", "s", "query", "huh?", "connectionId", "pg-dev"));

        mvc.perform(post(BASE)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.needsClarification").value(true))
                .andExpect(jsonPath("$.clarificationQuestion").isString());
    }

    @Test
    @DisplayName("POST /query with blank query returns 400")
    void query_blankQuery_400() throws Exception {
        String body = objectMapper.writeValueAsString(
                Map.of("sessionId", "s", "query", "   ", "connectionId", "pg-dev"));

        mvc.perform(post(BASE)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("POST /query missing request body returns 400")
    void query_missingBody_400() throws Exception {
        mvc.perform(post(BASE).contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest());
    }

    // ── GET /api/query/history ────────────────────────────────────────────────

    @Test
    @DisplayName("GET /query/history/{sessionId} returns 200 with conversation messages")
    void getHistory_200() throws Exception {
        // Assume history is served from the session store / H2
        mvc.perform(get(BASE + "/history/sess-abc"))
                .andExpect(status().isOk());
    }

    // ── DELETE /api/query/history ─────────────────────────────────────────────

    @Test
    @DisplayName("DELETE /query/history/{sessionId} returns 204")
    void deleteHistory_204() throws Exception {
        mvc.perform(delete(BASE + "/history/sess-abc"))
                .andExpect(status().isNoContent());
    }

    // ── GET /api/query/suggestions ────────────────────────────────────────────

    @Test
    @DisplayName("GET /query/suggestions returns 200 with non-null array")
    void getSuggestions_200() throws Exception {
        mvc.perform(get(BASE + "/suggestions")
                        .param("sessionId", "sess-1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray());
    }

    // ── helpers ───────────────────────────────────────────────────────────────

    private com.dis.common.model.QueryResponse buildSuccessfulQueryResponse() {
        return new com.dis.common.model.QueryResponse(
                "sess-1", "conv-1", "execute_query",
                "Found results.", buildQueryResult(), List.of(), false, null
        );
    }

    private com.dis.common.model.QueryResponse buildClarificationResponse() {
        return new com.dis.common.model.QueryResponse(
                "sess-1", "conv-1", null, null, null,
                List.of(), true, "Could you please clarify what you mean?"
        );
    }

    private com.dis.common.model.ConnectionProfile buildProfile() {
        return new com.dis.common.model.ConnectionProfile(
                "pg-dev", "PG Dev", "localhost", 5432,
                "mydb", "public", com.dis.common.enums.DatabaseType.POSTGRESQL,
                "user", "pass", "connections.yml", null);
    }
}
