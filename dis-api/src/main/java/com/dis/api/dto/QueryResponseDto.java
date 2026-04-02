package com.dis.api.dto;

import com.dis.common.model.QueryResult;

import java.util.List;

/**
 * Response envelope for {@code POST /api/query}.
 *
 * @param sessionId      Echoed session ID for client correlation.
 * @param conversationId Conversation thread ID (same as sessionId for now;
 *                       future multi-thread support).
 * @param toolUsed       Name of the tool that executed the query.
 * @param explanation    One-sentence AI explanation of what was done.
 * @param data           Structured query result (columns, rows, timing).
 * @param suggestions    Up to 4 follow-up query suggestions.
 * @param needsClarification  {@code true} when AI needs more info before routing.
 * @param clarificationQuestion  Question to show the user; {@code null} otherwise.
 */
public record QueryResponseDto(
    String          sessionId,
    String          conversationId,
    String          toolUsed,
    String          explanation,
    QueryResult     data,
    List<String>    suggestions,
    boolean         needsClarification,
    String          clarificationQuestion
) {
    /** Returns a response that requires user clarification before execution. */
    public static QueryResponseDto clarify(String sessionId, String question) {
        return new QueryResponseDto(sessionId, sessionId, null, null, null,
            List.of(), true, question);
    }
}
