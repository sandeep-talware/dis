package com.dis.ai.model;

import java.util.Collections;
import java.util.Map;

/**
 * Immutable record representing the structured JSON output of the
 * Gemini intent-detection call.
 *
 * <p>Produced by {@link com.dis.ai.service.IntentDetectionService} and
 * consumed by {@link com.dis.ai.router.ToolRouter} to select and execute
 * the appropriate tool.
 *
 * @param toolName              Name of the tool selected by Gemini.
 * @param parameters            Parameters extracted from the user query,
 *                              keyed by parameter name.
 * @param confidence            Gemini's self-reported confidence [0.0, 1.0].
 *                              Values below 0.6 trigger a clarification request.
 * @param explanation           One-sentence explanation of the interpretation.
 * @param rawUserQuery          Original user query before processing.
 * @param needsClarification    {@code true} when confidence is too low or the
 *                              request is genuinely ambiguous.
 * @param clarificationQuestion Question to ask the user; {@code null} when
 *                              {@code needsClarification} is {@code false}.
 *
 * @since 1.0.0
 */
public record IntentResult(
    String              toolName,
    Map<String, Object> parameters,
    float               confidence,
    String              explanation,
    String              rawUserQuery,
    boolean             needsClarification,
    String              clarificationQuestion   // null when needsClarification == false
) {

    /** Compact constructor — wraps parameters as unmodifiable. */
    public IntentResult {
        parameters = (parameters != null)
            ? Collections.unmodifiableMap(parameters)
            : Collections.emptyMap();
    }

    // ── Factory Methods ──────────────────────────────────────────────────────

    /**
     * Creates a confident, actionable intent result.
     *
     * @param toolName    resolved tool name
     * @param parameters  extracted parameters
     * @param confidence  confidence score
     * @param explanation human-readable interpretation
     * @param rawQuery    original user query
     * @return ready-to-route intent result
     */
    public static IntentResult confident(
        String toolName,
        Map<String, Object> parameters,
        float confidence,
        String explanation,
        String rawQuery
    ) {
        return new IntentResult(toolName, parameters, confidence, explanation, rawQuery, false, null);
    }

    /**
     * Creates an intent result that requests clarification from the user.
     *
     * @param rawQuery              original user query
     * @param clarificationQuestion question to surface in the UI
     * @param explanation           explanation of why clarification is needed
     * @return clarification-required result
     */
    public static IntentResult needsClarification(
        String rawQuery,
        String clarificationQuestion,
        String explanation
    ) {
        return new IntentResult(null, Map.of(), 0.0f, explanation, rawQuery, true, clarificationQuestion);
    }

    /**
     * Creates a fallback intent result used when Gemini returns unparseable JSON.
     *
     * @param rawQuery original user query
     * @return safe fallback that triggers clarification
     */
    public static IntentResult fallback(String rawQuery) {
        return new IntentResult(null, Map.of(), 0.0f,
            "Could not understand the request — please rephrase.",
            rawQuery, true,
            "I'm not sure what you'd like to do. Could you rephrase your question or "
            + "pick from the suggested actions below?");
    }

    /** Returns {@code true} if this result is ready to be routed to a tool. */
    public boolean isActionable() {
        return !needsClarification && toolName != null && !toolName.isBlank();
    }
}
