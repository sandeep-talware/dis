package com.dis.ai.service;

import com.dis.ai.model.ConversationMessage;
import com.dis.ai.model.IntentResult;
import com.dis.ai.prompt.PromptTemplates;
import com.dis.common.util.JsonUtils;
import com.dis.config.manager.ConnectionProfileManager;
import com.dis.tools.registry.ToolRegistry;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.ChatLanguageModel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.stream.Collectors;

/**
 * Core AI service: converts a natural-language user query into a structured
 * {@link IntentResult} by prompting Gemini 1.5 Flash.
 *
 * <h2>Flow</h2>
 * <ol>
 *   <li>Build system prompt from {@link PromptTemplates#INTENT_DETECTION_SYSTEM_PROMPT}
 *       injecting the tool catalog, active connections, and conversation history.</li>
 *   <li>Call Gemini with 10-second timeout.</li>
 *   <li>Parse the JSON response into {@link IntentResult}.</li>
 *   <li>Apply confidence threshold — if {@code confidence < 0.6}, set
 *       {@code needsClarification = true}.</li>
 *   <li>On any error (API timeout, malformed JSON, model error), return a safe
 *       {@link IntentResult#fallback(String)} rather than throwing.</li>
 * </ol>
 *
 * @since 1.0.0
 */
@Service
public class IntentDetectionService {

    private static final Logger log = LoggerFactory.getLogger(IntentDetectionService.class);

    /** Minimum confidence score for the result to be treated as actionable. */
    private static final float CONFIDENCE_THRESHOLD = 0.6f;

    /** Maximum characters from the model's raw JSON response to include in logs. */
    private static final int LOG_PREVIEW_LENGTH = 200;

    private final ChatLanguageModel chatModel;
    private final ToolRegistry       toolRegistry;
    private final ConnectionProfileManager profileManager;

    public IntentDetectionService(
        ChatLanguageModel      chatModel,
        ToolRegistry           toolRegistry,
        ConnectionProfileManager profileManager
    ) {
        this.chatModel      = chatModel;
        this.toolRegistry   = toolRegistry;
        this.profileManager = profileManager;
    }

    // ── Public API ────────────────────────────────────────────────────────────

    /**
     * Detects the user's intent and maps it to a tool invocation.
     *
     * <p>This method never throws — all errors are captured and returned as
     * a {@link IntentResult#fallback(String)} so the calling REST controller
     * can always produce a graceful response.
     *
     * @param query     the raw natural-language input from the user
     * @param sessionId the client session ID (for history lookup)
     * @param history   recent conversation messages for context injection
     * @return structured intent result; never {@code null}
     */
    public IntentResult detectIntent(
        String query,
        String sessionId,
        List<ConversationMessage> history
    ) {
        if (query == null || query.isBlank()) {
            return IntentResult.needsClarification(
                query, "What would you like to do with your database?", "Empty query received.");
        }

        log.debug("Detecting intent for session '{}': '{}'",
            sessionId, truncate(query, 100));

        // ── Build system prompt ────────────────────────────────────────────
        String systemPrompt = buildSystemPrompt(sessionId, history);

        // ── Call Gemini ────────────────────────────────────────────────────
        String rawResponse;
        try {
            rawResponse = chatModel.generate(
                SystemMessage.from(systemPrompt),
                UserMessage.from(query)
            ).content().text();
        } catch (Exception e) {
            log.warn("Gemini API call failed for session '{}': {}", sessionId, e.getMessage());
            return IntentResult.fallback(query);
        }

        log.debug("Gemini raw response (preview): {}", truncate(rawResponse, LOG_PREVIEW_LENGTH));

        // ── Parse JSON response ────────────────────────────────────────────
        return parseIntentResponse(rawResponse, query);
    }

    // ── Private — Prompt Building ──────────────────────────────────────────────

    /**
     * Builds the full system prompt by injecting tool catalog, active connections,
     * and conversation history into {@link PromptTemplates#INTENT_DETECTION_SYSTEM_PROMPT}.
     */
    private String buildSystemPrompt(String sessionId, List<ConversationMessage> history) {
        String toolCatalog    = toolRegistry.toPromptContext();
        String connections    = buildConnectionsContext(sessionId);
        String historyContext = history == null || history.isEmpty()
            ? "(no history)"
            : history.stream().map(ConversationMessage::toPromptLine)
                .collect(Collectors.joining("\n"));

        return PromptTemplates.fill(
            PromptTemplates.INTENT_DETECTION_SYSTEM_PROMPT,
            "TOOL_CATALOG",        toolCatalog,
            "ACTIVE_CONNECTIONS",  connections,
            "CONVERSATION_HISTORY", historyContext
        );
    }

    /**
     * Builds a compact string describing the active connection for the session.
     */
    private String buildConnectionsContext(String sessionId) {
        try {
            return profileManager.getActiveProfile(sessionId)
                .map(p -> String.format("  - id: %s, name: %s, type: %s, database: %s",
                    p.id(), p.name(), p.type(), p.database()))
                .orElse("  (no active connection — user must activate one first)");
        } catch (Exception e) {
            return "  (could not retrieve active connection: " + e.getMessage() + ")";
        }
    }

    // ── Private — JSON Parsing ─────────────────────────────────────────────────

    /**
     * Parses the Gemini JSON response into an {@link IntentResult}.
     *
     * <p>The model occasionally wraps its JSON in markdown fences ({@code ```json}).
     * This method strips those before parsing.  Any parse failure returns a
     * {@link IntentResult#fallback(String)}.
     */
    @SuppressWarnings("unchecked")
    private IntentResult parseIntentResponse(String rawResponse, String originalQuery) {
        String cleaned = cleanJsonResponse(rawResponse);

        Map<String, Object> parsed;
        try {
            parsed = JsonUtils.fromJson(cleaned, Map.class);
        } catch (Exception e) {
            log.warn("Failed to parse Gemini JSON response: {}. Raw: {}",
                e.getMessage(), truncate(rawResponse, LOG_PREVIEW_LENGTH));
            return IntentResult.fallback(originalQuery);
        }

        try {
            String  toolName   = stringOrNull(parsed, "toolName");
            Object  paramsObj  = parsed.get("parameters");
            float   confidence = floatOrDefault(parsed, "confidence", 0.5f);
            String  explanation = stringOrNull(parsed, "explanation");
            boolean needsClarif = boolOrDefault(parsed, "needsClarification", false);
            String  clarQuestion = stringOrNull(parsed, "clarificationQuestion");

            // Apply confidence threshold
            if (!needsClarif && confidence < CONFIDENCE_THRESHOLD) {
                log.debug("Confidence {:.2f} below threshold — requesting clarification", confidence);
                needsClarif  = true;
                clarQuestion = clarQuestion != null ? clarQuestion
                    : "I'm not confident about this. Could you provide more details?";
            }

            Map<String, Object> parameters = (paramsObj instanceof Map<?, ?> m)
                ? (Map<String, Object>) m
                : Map.of();

            return new IntentResult(
                toolName, parameters, confidence,
                explanation, originalQuery, needsClarif, clarQuestion
            );
        } catch (Exception e) {
            log.warn("Error constructing IntentResult from parsed JSON: {}", e.getMessage());
            return IntentResult.fallback(originalQuery);
        }
    }

    /**
     * Strips markdown code fences and leading/trailing whitespace from a response.
     */
    private String cleanJsonResponse(String raw) {
        if (raw == null) return "{}";
        return raw.replaceAll("(?s)```json\\s*", "")
                  .replaceAll("(?s)```\\s*",     "")
                  .trim();
    }

    // ── Typed extraction helpers ───────────────────────────────────────────────

    private String stringOrNull(Map<String, Object> map, String key) {
        Object val = map.get(key);
        if (val == null || "null".equals(val.toString())) return null;
        String s = val.toString().trim();
        return s.isEmpty() ? null : s;
    }

    private float floatOrDefault(Map<String, Object> map, String key, float def) {
        Object val = map.get(key);
        if (val == null) return def;
        if (val instanceof Number n) return n.floatValue();
        try { return Float.parseFloat(val.toString()); }
        catch (NumberFormatException e) { return def; }
    }

    private boolean boolOrDefault(Map<String, Object> map, String key, boolean def) {
        Object val = map.get(key);
        if (val == null) return def;
        if (val instanceof Boolean b) return b;
        return Boolean.parseBoolean(val.toString());
    }

    private static String truncate(String s, int max) {
        if (s == null || s.length() <= max) return s;
        return s.substring(0, max) + "...";
    }
}
