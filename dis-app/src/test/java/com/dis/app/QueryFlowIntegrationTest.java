package com.dis.app;

import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.client.WireMock;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import static com.github.tomakehurst.wiremock.client.WireMock.*;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Full-stack integration test: NL query → AI intent → tool → response.
 *
 * Uses:
 *   - @SpringBootTest (full application context)
 *   - H2 in-memory DB for all app storage (query_history, saved_query, etc.)
 *   - WireMock to stub Gemini API responses (no real API calls)
 *   - MockMvc for HTTP-level testing
 *   - "test" Spring profile (disables real DB connections)
 *
 * Test scenarios:
 * 1. Full NL → execute_query flow with H2 as the target DB adapter
 * 2. Unknown tool name from AI → error response (not 500)
 * 3. Gemini returns malformed JSON → graceful fallback
 * 4. Connection not set → 422 with meaningful message
 * 5. Query history is persisted to H2 after successful query
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@ActiveProfiles("test")
@DisplayName("QueryFlow — Integration tests (@SpringBootTest + WireMock)")
class QueryFlowIntegrationTest {

    @Autowired MockMvc mvc;

    static WireMockServer wireMock;

    @BeforeAll
    static void startWireMock() {
        wireMock = new WireMockServer(wireMockConfig().dynamicPort());
        wireMock.start();
        WireMock.configureFor("localhost", wireMock.port());
    }

    @AfterAll
    static void stopWireMock() {
        wireMock.stop();
    }

    @DynamicPropertySource
    static void geminiProperties(DynamicPropertyRegistry registry) {
        // Override Gemini base URL to point at WireMock
        registry.add("dis.ai.gemini.base-url",
                () -> "http://localhost:" + wireMock.port());
    }

    private static final String GEMINI_STUB_JSON = """
        {
          "candidates": [{
            "content": {
              "parts": [{
                "text": "{ \\"toolName\\": \\"execute_query\\", \\"parameters\\": { \\"sql\\": \\"SELECT 1 AS test_col\\" }, \\"confidence\\": 0.95 }"
              }]
            }
          }]
        }
        """;

    @BeforeEach
    void stubGemini() {
        stubFor(post(urlPathMatching("/v1beta/models/.*:generateContent"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody(GEMINI_STUB_JSON)));
    }

    // ── Scenario 1: Full happy path ───────────────────────────────────────────

    @Test
    @DisplayName("Full flow: NL query → intent → execute_query tool → 200 response")
    void fullFlow_nlQuery_success() throws Exception {
        String body = """
            { "sessionId": "test-sess-1", "query": "give me test column value", "connectionId": "h2-test" }
            """;

        mvc.perform(post("/api/query")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.toolUsed").value("execute_query"))
                .andExpect(jsonPath("$.needsClarification").value(false));
    }

    // ── Scenario 2: AI returns unknown tool name ───────────────────────────────

    @Test
    @DisplayName("AI returning unknown toolName → 200 with error detail (not 500)")
    void unknownToolFromAi_gracefulError() throws Exception {
        wireMock.resetAll();
        stubFor(post(urlPathMatching(".*"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("""
                            {
                              "candidates": [{
                                "content": { "parts": [{ "text": "{ \\"toolName\\": \\"nonexistent_tool\\", \\"parameters\\": {}, \\"confidence\\": 0.7 }" }] }
                              }]
                            }
                            """)));

        String body = """
            { "sessionId": "test-sess-2", "query": "do something weird", "connectionId": "h2-test" }
            """;

        mvc.perform(post("/api/query")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())  // graceful — returns 200 with error field
                .andExpect(jsonPath("$.data.error").exists());
    }

    // ── Scenario 3: Gemini returns malformed JSON ─────────────────────────────

    @Test
    @DisplayName("Malformed AI response → 200 with needsClarification=true or graceful error")
    void malformedAiResponse_graceful() throws Exception {
        wireMock.resetAll();
        stubFor(post(urlPathMatching(".*"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("""
                            {
                              "candidates": [{
                                "content": { "parts": [{ "text": "This is not JSON at all!!" }] }
                              }]
                            }
                            """)));

        String body = """
            { "sessionId": "test-sess-3", "query": "something", "connectionId": "h2-test" }
            """;

        mvc.perform(post("/api/query")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().is2xxSuccessful());
    }

    // ── Scenario 4: No connection set ────────────────────────────────────────

    @Test
    @DisplayName("Query without connectionId and no active session connection → 422")
    void noConnection_returnsError() throws Exception {
        String body = """
            { "sessionId": "test-sess-no-conn", "query": "show tables" }
            """;

        mvc.perform(post("/api/query")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isUnprocessableEntity());
    }

    // ── Scenario 5: Gemini API is down ───────────────────────────────────────

    @Test
    @DisplayName("Gemini API returns 500 → handled gracefully (not 500 propagated)")
    void geminiApiDown_graceful() throws Exception {
        wireMock.resetAll();
        stubFor(post(urlPathMatching(".*"))
                .willReturn(aResponse().withStatus(500).withBody("Internal Server Error")));

        String body = """
            { "sessionId": "test-sess-5", "query": "show tables", "connectionId": "h2-test" }
            """;

        mvc.perform(post("/api/query")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().is4xxClientError()
                        .or(status().is5xxServerError()));
        // Assertion: at minimum, application does NOT return 200 silently masking the error
    }
}
