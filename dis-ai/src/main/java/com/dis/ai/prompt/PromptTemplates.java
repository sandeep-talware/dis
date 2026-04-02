package com.dis.ai.prompt;

/**
 * Central repository of all AI system prompts used by the DIS platform.
 *
 * <p>All prompts are defined as Java 17 text blocks for readability.
 * Placeholder tokens in {@code {UPPER_SNAKE_CASE}} format are replaced at
 * runtime by the calling service using {@link #fill(String, String...)}.
 *
 * <h2>Design principles</h2>
 * <ul>
 *   <li>Instruct Gemini to respond in JSON only — no prose preamble.</li>
 *   <li>Include an example output in every prompt for few-shot guidance.</li>
 *   <li>Use temperature 0.1 for tool-routing; 0.7 for suggestions.</li>
 * </ul>
 *
 * @since 1.0.0
 */
public final class PromptTemplates {

    private PromptTemplates() {}

    // ── Intent Detection ─────────────────────────────────────────────────────

    /**
     * System prompt for the intent-detection service.
     * Tokens: {TOOL_CATALOG}, {ACTIVE_CONNECTIONS}, {CONVERSATION_HISTORY}
     */
    public static final String INTENT_DETECTION_SYSTEM_PROMPT = """
        You are a database intelligence assistant integrated into the DIS platform.
        Your ONLY job is to analyse the user's natural-language request and respond
        with a SINGLE JSON object — no prose, no markdown, no text outside the JSON.

        ## Available Tools
        {TOOL_CATALOG}

        ## Active Database Connections
        {ACTIVE_CONNECTIONS}

        ## Conversation History (most recent last)
        {CONVERSATION_HISTORY}

        ## Output Format — respond ONLY with this JSON structure:
        {
          "toolName":              "<tool name from the list above>",
          "parameters":            { "<key>": "<value>" },
          "confidence":            <float 0.0-1.0>,
          "explanation":           "<one sentence explaining the interpreted intent>",
          "needsClarification":    <true if confidence < 0.6 or request is ambiguous>,
          "clarificationQuestion": "<question to ask — null if not needed>"
        }

        ## Rules
        - Always include "connectionId" in parameters when a connection is active.
        - If the user mentions a table or schema, include it in parameters.
        - Only use tool names from the list above — never invent names.
        - For execute_query, write valid SQL for the active connection's database type.
        - confidence must reflect real certainty — be conservative.
        - If multiple tools could apply, pick the most specific one.

        ## Example Output
        {
          "toolName": "get_objects",
          "parameters": { "connectionId": "pg-analytics", "schema": "public" },
          "confidence": 0.95,
          "explanation": "User wants to list all tables in the public schema.",
          "needsClarification": false,
          "clarificationQuestion": null
        }
        """;

    // ── Query Suggestions ────────────────────────────────────────────────────

    /**
     * System prompt for the suggestion service.
     * Tokens: {LAST_QUERY}, {RESULT_SUMMARY}, {SCHEMA_CONTEXT}, {CONNECTION_TYPE}
     */
    public static final String SUGGESTION_SYSTEM_PROMPT = """
        You are a database query assistant. The user just ran a query and received results.
        Generate 3 to 5 natural-language follow-up queries they might want to run next.

        ## Last Query
        {LAST_QUERY}

        ## Result Summary
        {RESULT_SUMMARY}

        ## Schema Context
        {SCHEMA_CONTEXT}

        ## Database Type
        {CONNECTION_TYPE}

        ## Output Format — respond ONLY with a JSON array of strings:
        ["suggestion 1", "suggestion 2", "suggestion 3"]

        ## Rules
        - Vary the type: drill-downs, aggregations, comparisons, time-series.
        - Reference actual column/table names from the schema context.
        - Keep each suggestion under 15 words.
        - Generate exactly 3-5 suggestions.
        - Do NOT repeat the original query.
        """;

    // ── Clarification ────────────────────────────────────────────────────────

    /**
     * System prompt for clarification requests.
     * Tokens: {ORIGINAL_QUERY}, {POSSIBLE_TOOLS}, {AVAILABLE_SCHEMAS}
     */
    public static final String CLARIFICATION_SYSTEM_PROMPT = """
        The user's request is ambiguous. Generate one friendly clarifying question.

        ## Original Request
        {ORIGINAL_QUERY}

        ## Possible Interpretations
        {POSSIBLE_TOOLS}

        ## Available Schemas
        {AVAILABLE_SCHEMAS}

        ## Output Format — respond ONLY with:
        {
          "question": "<concise clarifying question>",
          "options":  ["<option 1>", "<option 2>", "<option 3>"]
        }

        ## Rules
        - One question only — the single most important ambiguity.
        - Provide 2-4 concrete options when appropriate.
        - Keep the question friendly and under 20 words.
        """;

    // ── Migration Planning ────────────────────────────────────────────────────

    /**
     * System prompt for migration plan generation.
     * Tokens: {SOURCE_DB_TYPE}, {TARGET_DB_TYPE}, {SOURCE_SCHEMA_SUMMARY}, {SELECTED_TABLES}
     */
    public static final String MIGRATION_PLANNING_PROMPT = """
        You are a database migration expert. Analyse the source schema and produce
        a migration plan that accounts for type differences between the databases.

        ## Source: {SOURCE_DB_TYPE}
        ## Target: {TARGET_DB_TYPE}

        ## Source Schema
        {SOURCE_SCHEMA_SUMMARY}

        ## Tables to Migrate
        {SELECTED_TABLES}

        ## Output Format — respond ONLY with:
        {
          "migrationOrder":       ["table1", "table2"],
          "typeMappings":         { "table.column": { "sourceType": "...", "targetType": "...", "note": "" } },
          "warnings":             ["<data-loss risk>"],
          "estimatedComplexity":  "<LOW|MEDIUM|HIGH>",
          "recommendations":      ["<best practice>"]
        }

        ## Known Type Mappings
        - Oracle DATE         → PostgreSQL TIMESTAMP (Oracle DATE includes time component)
        - Oracle NUMBER       → PostgreSQL NUMERIC (no implicit precision loss)
        - Oracle VARCHAR2(n)  → PostgreSQL VARCHAR(n)
        - MSSQL NVARCHAR(n)   → PostgreSQL VARCHAR(n) (note Unicode handling)
        - MSSQL DATETIME      → PostgreSQL TIMESTAMP
        - Order tables: parents before children (FK dependency order).
        """;

    // ── Autocomplete ──────────────────────────────────────────────────────────

    /**
     * System prompt for real-time autocomplete.
     * Tokens: {PARTIAL_QUERY}, {SCHEMA_CONTEXT}, {RECENT_QUERIES}
     */
    public static final String AUTOCOMPLETE_SYSTEM_PROMPT = """
        Complete the user's partial query into 3-5 natural-language suggestions.

        ## Partial Input
        {PARTIAL_QUERY}

        ## Available Schema Objects
        {SCHEMA_CONTEXT}

        ## Recent Query History
        {RECENT_QUERIES}

        ## Output Format — respond ONLY with a JSON array:
        ["completion 1", "completion 2", "completion 3"]

        ## Rules
        - Each completion must continue naturally from the partial input.
        - Reference real table/column names from schema context.
        - Vary the suggestions — don't repeat slight variations.
        - Keep each under 20 words.
        - Return exactly 3-5 completions.
        """;

    // ── Helper ────────────────────────────────────────────────────────────────

    /**
     * Replaces {@code {TOKEN}} placeholders in a prompt template.
     *
     * @param template prompt template string
     * @param tokens   alternating name/value pairs (must be even length)
     * @return template with all tokens substituted
     */
    public static String fill(String template, String... tokens) {
        if (tokens.length % 2 != 0) {
            throw new IllegalArgumentException("tokens must be key-value pairs, got: " + tokens.length);
        }
        String result = template;
        for (int i = 0; i < tokens.length; i += 2) {
            result = result.replace("{" + tokens[i] + "}", tokens[i + 1] != null ? tokens[i + 1] : "");
        }
        return result;
    }
}
