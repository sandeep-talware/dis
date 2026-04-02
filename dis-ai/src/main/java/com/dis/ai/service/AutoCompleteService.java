package com.dis.ai.service;

import com.dis.ai.prompt.PromptTemplates;
import com.dis.common.util.JsonUtils;
import com.dis.config.manager.ConnectionProfileManager;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.ChatLanguageModel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.*;

/**
 * Provides real-time natural-language query completions as the user types.
 *
 * <h2>Two-stage completion strategy</h2>
 * <ol>
 *   <li><strong>Prefix match:</strong> The service first checks the session's
 *       conversation history for queries that start with the partial input.
 *       These are returned immediately without an API call.</li>
 *   <li><strong>AI completion:</strong> If prefix matching yields fewer than
 *       3 results, Gemini is called with the partial query and schema context
 *       to generate semantic completions.</li>
 * </ol>
 *
 * <p>Gemini errors never surface to the user — the method falls back to
 * prefix-only results or an empty list.
 *
 * @since 1.0.0
 */
@Service
public class AutoCompleteService {

    private static final Logger log = LoggerFactory.getLogger(AutoCompleteService.class);
    private static final int MIN_QUERY_LENGTH = 3;
    private static final int MAX_RESULTS      = 5;

    private final ChatLanguageModel          chatModel;
    private final ConversationService        conversationService;
    private final ConnectionProfileManager   profileManager;

    public AutoCompleteService(
        ChatLanguageModel        chatModel,
        ConversationService      conversationService,
        ConnectionProfileManager profileManager
    ) {
        this.chatModel           = chatModel;
        this.conversationService = conversationService;
        this.profileManager      = profileManager;
    }

    /**
     * Returns autocomplete suggestions for a partial natural-language query.
     *
     * <p>Returns an empty list if the partial query is shorter than
     * {@value #MIN_QUERY_LENGTH} characters.
     *
     * @param partialQuery  what the user has typed so far
     * @param sessionId     active session ID (for history context)
     * @param connectionId  active connection profile ID (for schema context)
     * @return list of completion suggestions; never {@code null}
     */
    public List<String> autocomplete(String partialQuery, String sessionId, String connectionId) {
        if (partialQuery == null || partialQuery.trim().length() < MIN_QUERY_LENGTH) {
            return Collections.emptyList();
        }

        String trimmed = partialQuery.trim();

        // ── Stage 1: prefix match from history ────────────────────────────
        List<String> prefixMatches = conversationService.getHistory(sessionId).stream()
            .filter(m -> "user".equals(m.role()))
            .map(m -> m.content())
            .filter(c -> c.toLowerCase().startsWith(trimmed.toLowerCase()) && !c.equalsIgnoreCase(trimmed))
            .distinct()
            .limit(MAX_RESULTS)
            .toList();

        if (prefixMatches.size() >= MAX_RESULTS) {
            return prefixMatches;
        }

        // ── Stage 2: AI semantic completions ──────────────────────────────
        String schemaContext  = buildSchemaContext(connectionId, sessionId);
        String recentQueries  = buildRecentQueriesContext(sessionId);

        String systemPrompt = PromptTemplates.fill(
            PromptTemplates.AUTOCOMPLETE_SYSTEM_PROMPT,
            "PARTIAL_QUERY",  trimmed,
            "SCHEMA_CONTEXT", schemaContext,
            "RECENT_QUERIES", recentQueries
        );

        List<String> aiCompletions = Collections.emptyList();
        try {
            String raw = chatModel.generate(
                SystemMessage.from(systemPrompt),
                UserMessage.from("Complete this query: " + trimmed)
            ).content().text();
            aiCompletions = parseCompletionList(raw);
        } catch (Exception e) {
            log.debug("Autocomplete AI call failed: {}", e.getMessage());
        }

        // Merge: prefix matches first, then AI, deduplicated
        Set<String> seen = new LinkedHashSet<>(prefixMatches);
        seen.addAll(aiCompletions);
        return seen.stream()
            .filter(s -> !s.equalsIgnoreCase(trimmed))  // exclude exact input
            .limit(MAX_RESULTS)
            .toList();
    }

    // ── Private ────────────────────────────────────────────────────────────────

    private String buildSchemaContext(String connectionId, String sessionId) {
        if (connectionId == null || connectionId.isBlank()) {
            return profileManager.getActiveProfile(sessionId)
                .map(p -> "Active connection: " + p.name() + " (" + p.type() + ")")
                .orElse("(no active connection)");
        }
        return profileManager.getSummary(connectionId)
            .map(s -> "Connection: " + s.name() + " (" + s.type() + ") on " + s.host())
            .orElse("(connection not found)");
    }

    private String buildRecentQueriesContext(String sessionId) {
        List<String> recent = conversationService.getHistory(sessionId).stream()
            .filter(m -> "user".equals(m.role()))
            .map(m -> m.content())
            .distinct()
            .limit(5)
            .toList();
        return recent.isEmpty() ? "(none)" : String.join("\n", recent);
    }

    @SuppressWarnings("unchecked")
    private List<String> parseCompletionList(String raw) {
        String cleaned = raw.replaceAll("(?s)```json\\s*", "")
                            .replaceAll("(?s)```\\s*",     "")
                            .trim();
        if (!cleaned.startsWith("[")) return Collections.emptyList();
        try {
            List<Object> parsed = JsonUtils.fromJson(cleaned, List.class);
            return parsed.stream()
                .filter(s -> s instanceof String)
                .map(Object::toString)
                .filter(s -> !s.isBlank())
                .limit(MAX_RESULTS)
                .toList();
        } catch (Exception e) {
            return Collections.emptyList();
        }
    }
}
