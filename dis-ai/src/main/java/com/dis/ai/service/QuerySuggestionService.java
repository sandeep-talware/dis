package com.dis.ai.service;

import com.dis.ai.prompt.PromptTemplates;
import com.dis.common.model.ConnectionProfile;
import com.dis.common.model.QueryResult;
import com.dis.common.util.JsonUtils;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.ChatLanguageModel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import java.util.Collections;
import java.util.List;

/**
 * Generates 3–5 natural-language follow-up query suggestions after each
 * tool execution using Gemini 1.5 Flash.
 *
 * <p>Suggestions are contextually relevant to:
 * <ul>
 *   <li>The last query result (columns, row count, sample values).</li>
 *   <li>The active connection's database type (for SQL dialect hints).</li>
 * </ul>
 *
 * <p>Uses the {@code suggestionChatModel} bean which has a higher temperature
 * (0.7) for more creative and varied suggestions.
 *
 * <p>All errors are caught and an empty list is returned so suggestion
 * failures never break the main query response.
 *
 * @since 1.0.0
 */
@Service
public class QuerySuggestionService {

    private static final Logger log = LoggerFactory.getLogger(QuerySuggestionService.class);
    private static final List<String> EMPTY = Collections.emptyList();
    private static final int MAX_SUGGESTIONS = 5;

    private final ChatLanguageModel suggestionModel;

    public QuerySuggestionService(
        @Qualifier("suggestionChatModel") ChatLanguageModel suggestionModel
    ) {
        this.suggestionModel = suggestionModel;
    }

    /**
     * Generates follow-up query suggestions based on the last query result.
     *
     * @param lastResult   the result of the most recently executed query
     * @param profile      the active connection profile (for DB type context)
     * @param lastQuery    the natural-language query that produced the result
     * @return list of 3–5 suggestion strings; empty list on any error
     */
    public List<String> suggest(
        QueryResult lastResult,
        ConnectionProfile profile,
        String lastQuery
    ) {
        if (lastResult == null || profile == null) return EMPTY;

        String resultSummary = buildResultSummary(lastResult);
        String schemaContext = buildSchemaContext(lastResult);

        String systemPrompt = PromptTemplates.fill(
            PromptTemplates.SUGGESTION_SYSTEM_PROMPT,
            "LAST_QUERY",    lastQuery != null ? lastQuery : "(unknown)",
            "RESULT_SUMMARY", resultSummary,
            "SCHEMA_CONTEXT", schemaContext,
            "CONNECTION_TYPE", profile.type().name()
        );

        try {
            String raw = suggestionModel.generate(
                SystemMessage.from(systemPrompt),
                UserMessage.from("Generate follow-up suggestions.")
            ).content().text();

            return parseSuggestionList(raw);
        } catch (Exception e) {
            log.warn("Failed to generate suggestions: {}", e.getMessage());
            return EMPTY;
        }
    }

    // ── Private ────────────────────────────────────────────────────────────────

    /** Builds a compact summary of the result for prompt injection. */
    private String buildResultSummary(QueryResult result) {
        if (!result.hasRows()) return "Query returned no rows.";
        return String.format(
            "%d row(s) returned. Columns: %s. Execution time: %d ms. %s",
            result.rowCount(),
            String.join(", ", result.columns()),
            result.executionTimeMs(),
            result.truncated() ? "(result was truncated at row limit)" : ""
        );
    }

    /** Extracts column names as a schema context hint. */
    private String buildSchemaContext(QueryResult result) {
        if (result.columns().isEmpty()) return "(no schema context)";
        return "Columns visible in result: " + String.join(", ", result.columns());
    }

    /** Parses a JSON array of strings from the model's response. */
    @SuppressWarnings("unchecked")
    private List<String> parseSuggestionList(String raw) {
        String cleaned = raw.replaceAll("(?s)```json\\s*", "")
                            .replaceAll("(?s)```\\s*",     "")
                            .trim();
        if (!cleaned.startsWith("[")) {
            log.warn("Suggestion response is not a JSON array: {}", cleaned);
            return EMPTY;
        }
        try {
            List<Object> parsed = JsonUtils.fromJson(cleaned, List.class);
            return parsed.stream()
                .filter(s -> s instanceof String)
                .map(Object::toString)
                .filter(s -> !s.isBlank())
                .limit(MAX_SUGGESTIONS)
                .toList();
        } catch (Exception e) {
            log.warn("Failed to parse suggestion JSON: {}", e.getMessage());
            return EMPTY;
        }
    }
}
