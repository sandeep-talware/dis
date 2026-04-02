package com.dis.ai.engine;

import com.dis.ai.gemini.GeminiChatService;
import com.dis.common.model.IntentResult;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.*;

import java.util.Map;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Unit tests for GeminiIntentEngine / IntentDetectionService.
 *
 * Strategy: mock GeminiChatService to return controlled JSON IR responses.
 * Tests verify:
 * - Correct toolName extraction for each NL query pattern
 * - Parameter key/value extraction from JSON
 * - Confidence threshold handling
 * - Malformed JSON response → fallback / exception
 * - Empty input → error result
 * - Context from previous conversation propagated to prompt
 */
@DisplayName("IntentDetectionService — unit tests")
class IntentDetectionServiceTest {

    @Mock GeminiChatService mockGemini;

    GeminiIntentEngine engine;

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);
        engine = new GeminiIntentEngine(mockGemini);
    }

    // ── toolName detection ────────────────────────────────────────────────────

    @ParameterizedTest(name = "NL: \"{0}\" → tool: {1}")
    @CsvSource({
        "show all tables in conn1,          schema_browser",
        "list schemas for my connection,    schema_browser",
        "describe the customer table,       schema_browser",
        "what columns does orders have,     schema_browser",
        "show me the first 10 rows of users,execute_query",
        "run SELECT * FROM employees,       execute_query",
        "how many records in invoices,      execute_query",
        "explain the query SELECT * FROM t, explain_plan",
        "migrate conn1 to conn2,            start_migration",
        "test connection to oracle_prod,    test_connection",
        "check if the database is healthy,  test_connection",
    })
    @DisplayName("parse() extracts correct toolName from NL query")
    void parse_correctToolName(String nlQuery, String expectedTool) throws Exception {
        String fakeJson = """
            {
              "toolName": "%s",
              "parameters": { "connectionId": "conn1" },
              "confidence": 0.95
            }
            """.formatted(expectedTool);
        when(mockGemini.chat(anyString(), eq(nlQuery))).thenReturn(fakeJson);

        IntentResult result = engine.parse(nlQuery, null);

        assertThat(result.toolName()).isEqualTo(expectedTool);
        assertThat(result.confidence()).isGreaterThan(0.5);
    }

    // ── parameter extraction ──────────────────────────────────────────────────

    @Test
    @DisplayName("parse() extracts connectionId parameter from JSON IR")
    void parse_extractsConnectionId() throws Exception {
        String json = """
            {
              "toolName": "execute_query",
              "parameters": { "connectionId": "oracle_prod", "sql": "SELECT * FROM T" },
              "confidence": 0.9
            }
            """;
        when(mockGemini.chat(anyString(), anyString())).thenReturn(json);

        IntentResult result = engine.parse("show me table T on oracle_prod", null);

        assertThat(result.parameters()).containsKey("connectionId");
        assertThat(result.parameters().get("connectionId")).isEqualTo("oracle_prod");
    }

    @Test
    @DisplayName("parse() extracts tableName parameter from JSON for migration query")
    void parse_migrationParameters() throws Exception {
        String json = """
            {
              "toolName": "start_migration",
              "parameters": {
                "sourceConnectionId": "conn1",
                "targetConnectionId": "conn2",
                "tables": ["orders", "customers"]
              },
              "confidence": 0.88
            }
            """;
        when(mockGemini.chat(anyString(), anyString())).thenReturn(json);

        IntentResult result = engine.parse("migrate orders and customers from conn1 to conn2", null);

        assertThat(result.toolName()).isEqualTo("start_migration");
        assertThat(result.parameters()).containsKey("sourceConnectionId");
        assertThat(result.parameters()).containsKey("targetConnectionId");
    }

    // ── malformed JSON ────────────────────────────────────────────────────────

    @Test
    @DisplayName("parse() handles malformed JSON with fallback IntentResult")
    void parse_malformedJson_fallback() throws Exception {
        when(mockGemini.chat(anyString(), anyString()))
                .thenReturn("This is not valid JSON at all!");

        // Should not throw — should return a low-confidence fallback
        IntentResult result = engine.parse("some query", null);

        assertThat(result).isNotNull();
        assertThat(result.confidence()).isLessThan(0.5);
    }

    // ── empty / blank input ───────────────────────────────────────────────────

    @Test
    @DisplayName("parse() throws IllegalArgumentException for blank input")
    void parse_blankInput_throws() {
        assertThatThrownBy(() -> engine.parse("   ", null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("blank");
    }

    // ── confidence threshold ──────────────────────────────────────────────────

    @Test
    @DisplayName("parse() returns result with confidence from JSON response")
    void parse_confidenceValue() throws Exception {
        String json = """
            { "toolName": "execute_query", "parameters": {}, "confidence": 0.72 }
            """;
        when(mockGemini.chat(anyString(), anyString())).thenReturn(json);

        IntentResult result = engine.parse("run some query", null);

        assertThat(result.confidence()).isEqualTo(0.72);
    }

    // ── conversation context ──────────────────────────────────────────────────

    @Test
    @DisplayName("parse() with non-null context includes context in the prompt sent to Gemini")
    void parse_withContext_includesContextInPrompt() throws Exception {
        String json = """
            { "toolName": "execute_query", "parameters": {}, "confidence": 0.8 }
            """;
        when(mockGemini.chat(anyString(), anyString())).thenReturn(json);

        String context = "Previous query was about employees table.";
        engine.parse("show me managers", context);

        // Verify Gemini was called with a system prompt that includes the context
        verify(mockGemini).chat(argThat(prompt -> prompt.contains("employees table")), anyString());
    }

    // ── Gemini API failure ────────────────────────────────────────────────────

    @Test
    @DisplayName("parse() propagates GeminiChatService exception as RuntimeException")
    void parse_geminiThrows_propagatesException() throws Exception {
        when(mockGemini.chat(anyString(), anyString()))
                .thenThrow(new RuntimeException("Gemini quota exceeded"));

        assertThatThrownBy(() -> engine.parse("show tables", null))
                .hasMessageContaining("Gemini quota exceeded");
    }
}
