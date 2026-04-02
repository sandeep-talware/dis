package com.dis.ai.router;

import com.dis.adapter.api.DatabaseAdapter;
import com.dis.ai.model.IntentResult;
import com.dis.ai.service.ConversationService;
import com.dis.ai.service.QuerySuggestionService;
import com.dis.common.exception.ConfigurationException;
import com.dis.common.model.ConnectionProfile;
import com.dis.common.model.QueryResult;
import com.dis.tools.api.Tool;
import com.dis.tools.api.ToolExecutionContext;
import com.dis.tools.api.ToolResult;
import com.dis.tools.registry.ToolRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.*;

/**
 * Routes a parsed {@link IntentResult} to the correct {@link Tool} and
 * executes it, returning a {@link ToolResult} enriched with query suggestions.
 *
 * <h2>Routing flow</h2>
 * <ol>
 *   <li>Check if intent needs clarification — if so, return immediately with
 *       a clarification response.</li>
 *   <li>Look up the tool by name from {@link ToolRegistry}.</li>
 *   <li>Resolve the {@link DatabaseAdapter} via {@link AdapterResolver}.</li>
 *   <li>Build a {@link ToolExecutionContext} and call {@link Tool#execute}.</li>
 *   <li>Record messages in {@link ConversationService}.</li>
 *   <li>Asynchronously generate follow-up suggestions.</li>
 * </ol>
 *
 * <h2>Error handling</h2>
 * <p>Tool not found → returns a failure result asking for clarification.
 * Adapter resolution failure → returns a failure result with the error message.
 * Tool execution failure → returns a failure result (does not re-throw).
 *
 * @since 1.0.0
 */
@Service
public class ToolRouter {

    private static final Logger log = LoggerFactory.getLogger(ToolRouter.class);

    private final ToolRegistry           toolRegistry;
    private final AdapterResolver        adapterResolver;
    private final ConversationService    conversationService;
    private final QuerySuggestionService suggestionService;

    public ToolRouter(
        ToolRegistry           toolRegistry,
        AdapterResolver        adapterResolver,
        ConversationService    conversationService,
        QuerySuggestionService suggestionService
    ) {
        this.toolRegistry        = toolRegistry;
        this.adapterResolver     = adapterResolver;
        this.conversationService = conversationService;
        this.suggestionService   = suggestionService;
    }

    // ── Public API ────────────────────────────────────────────────────────────

    /**
     * Routes the intent to a tool, executes it, and returns the result.
     *
     * @param intent    parsed intent from the AI engine
     * @param sessionId active client session
     * @return tool result; never {@code null}
     */
    public ToolRouterResponse route(IntentResult intent, String sessionId) {
        Objects.requireNonNull(intent, "intent must not be null");

        // ── Clarification required ────────────────────────────────────────
        if (intent.needsClarification()) {
            log.debug("Intent requires clarification for session '{}': {}",
                sessionId, intent.clarificationQuestion());
            conversationService.addMessage(sessionId,
                com.dis.ai.model.ConversationMessage.assistant(
                    intent.clarificationQuestion() != null
                    ? intent.clarificationQuestion()
                    : intent.explanation()));
            return ToolRouterResponse.clarification(
                intent.clarificationQuestion(), intent.explanation());
        }

        // ── Tool lookup ───────────────────────────────────────────────────
        Optional<Tool> toolOpt = toolRegistry.getTool(intent.toolName());
        if (toolOpt.isEmpty()) {
            String error = String.format(
                "No tool registered with name '%s'. Available tools: %s",
                intent.toolName(),
                toolRegistry.listTools().stream().map(t -> t.name()).toList());
            log.warn(error);
            return ToolRouterResponse.error(error);
        }
        Tool tool = toolOpt.get();

        // ── Adapter resolution ────────────────────────────────────────────
        String connectionId = extractConnectionId(intent);
        DatabaseAdapter  adapter;
        ConnectionProfile profile;
        try {
            adapter = adapterResolver.resolvePreferExplicit(connectionId, sessionId);
            profile = adapterResolver.resolveProfile(connectionId);
        } catch (ConfigurationException e) {
            log.warn("Adapter resolution failed for session '{}': {}", sessionId, e.getMessage());
            return ToolRouterResponse.error(
                "No active database connection. Please activate a connection first. " +
                "Error: " + e.getMessage());
        }

        // ── Build execution context ───────────────────────────────────────
        ToolExecutionContext ctx = new ToolExecutionContext(
            sessionId, adapter, profile,
            intent.parameters(), intent.rawUserQuery()
        );

        // ── Execute ───────────────────────────────────────────────────────
        log.info("Routing to tool '{}' for session '{}' (connection: {})",
            tool.getName(), sessionId, connectionId);
        ToolResult result;
        try {
            result = tool.execute(ctx);
        } catch (Exception e) {
            log.error("Tool '{}' threw exception: {}", tool.getName(), e.getMessage(), e);
            return ToolRouterResponse.error(
                "Tool execution failed: " + e.getMessage());
        }

        // ── Record conversation ───────────────────────────────────────────
        conversationService.addMessage(sessionId,
            com.dis.ai.model.ConversationMessage.user(intent.rawUserQuery()));
        conversationService.addMessage(sessionId,
            com.dis.ai.model.ConversationMessage.assistant(
                result.explanation() != null ? result.explanation() : "(tool executed)"));

        // ── Generate suggestions (best-effort) ────────────────────────────
        List<String> suggestions = Collections.emptyList();
        if (result.hasData()) {
            try {
                suggestions = suggestionService.suggest(
                    result.data(), profile, intent.rawUserQuery());
            } catch (Exception e) {
                log.debug("Suggestion generation failed (non-critical): {}", e.getMessage());
            }
        }

        return ToolRouterResponse.success(result, suggestions, intent);
    }

    // ── Private ────────────────────────────────────────────────────────────────

    private String extractConnectionId(IntentResult intent) {
        Object id = intent.parameters().get("connectionId");
        return id != null && !id.toString().isBlank() ? id.toString().trim() : null;
    }

    // ── Inner Result Type ─────────────────────────────────────────────────────

    /**
     * Wraps the full router response including the tool result, suggestions,
     * and routing metadata.
     *
     * @param type        TOOL_RESULT | CLARIFICATION | ERROR
     * @param toolResult  the tool execution result; null for CLARIFICATION/ERROR
     * @param suggestions follow-up query suggestions; empty list if none
     * @param intent      the resolved intent; null for ERROR
     * @param message     clarification question or error message; null for TOOL_RESULT
     */
    public record ToolRouterResponse(
        ResponseType type,
        ToolResult   toolResult,
        List<String> suggestions,
        IntentResult intent,
        String       message
    ) {
        public enum ResponseType { TOOL_RESULT, CLARIFICATION, ERROR }

        public static ToolRouterResponse success(
            ToolResult tool, List<String> suggestions, IntentResult intent
        ) {
            return new ToolRouterResponse(
                ResponseType.TOOL_RESULT, tool, suggestions, intent, null);
        }

        public static ToolRouterResponse clarification(String question, String explanation) {
            return new ToolRouterResponse(
                ResponseType.CLARIFICATION, null, List.of(), null,
                question != null ? question : explanation);
        }

        public static ToolRouterResponse error(String message) {
            return new ToolRouterResponse(ResponseType.ERROR, null, List.of(), null, message);
        }

        public boolean isSuccess()       { return type == ResponseType.TOOL_RESULT; }
        public boolean needsClarif()     { return type == ResponseType.CLARIFICATION; }
        public boolean isError()         { return type == ResponseType.ERROR; }
    }
}
