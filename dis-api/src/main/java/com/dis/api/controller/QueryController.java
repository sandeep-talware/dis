package com.dis.api.controller;

import com.dis.ai.model.ConversationMessage;
import com.dis.ai.model.IntentResult;
import com.dis.ai.router.ToolRouter;
import com.dis.ai.service.AutoCompleteService;
import com.dis.ai.service.ConversationService;
import com.dis.ai.service.IntentDetectionService;
import com.dis.ai.service.QuerySuggestionService;
import com.dis.api.dto.*;
import com.dis.common.model.ConnectionProfile;
import com.dis.config.manager.ConnectionProfileManager;
import com.dis.tools.api.ToolResult;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.*;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * REST controller for the natural-language query interface.
 *
 * <p>Orchestrates the full AI query pipeline:
 * <ol>
 *   <li>Parse intent via {@link IntentDetectionService} (Gemini).</li>
 *   <li>Route to tool via {@link ToolRouter}.</li>
 *   <li>Generate follow-up suggestions.</li>
 *   <li>Persist to conversation history.</li>
 * </ol>
 *
 * @since 1.0.0
 */
@RestController
@RequestMapping("/api/query")
@Validated
@Tag(name = "Query", description = "Natural-language database query interface")
public class QueryController {

    private final IntentDetectionService intentService;
    private final ToolRouter             toolRouter;
    private final ConversationService    conversationService;
    private final QuerySuggestionService suggestionService;
    private final AutoCompleteService    autoCompleteService;
    private final ConnectionProfileManager profileManager;

    public QueryController(
        IntentDetectionService  intentService,
        ToolRouter              toolRouter,
        ConversationService     conversationService,
        QuerySuggestionService  suggestionService,
        AutoCompleteService     autoCompleteService,
        ConnectionProfileManager profileManager
    ) {
        this.intentService       = intentService;
        this.toolRouter          = toolRouter;
        this.conversationService = conversationService;
        this.suggestionService   = suggestionService;
        this.autoCompleteService = autoCompleteService;
        this.profileManager      = profileManager;
    }

    // ── Main Query Endpoint ───────────────────────────────────────────────────

    /**
     * Processes a natural-language query through the full AI pipeline.
     *
     * <p>Flow:
     * <ol>
     *   <li>Record user message in conversation history.</li>
     *   <li>Detect intent via Gemini.</li>
     *   <li>If clarification needed, return clarification response.</li>
     *   <li>Route intent to the selected tool.</li>
     *   <li>Generate follow-up suggestions.</li>
     *   <li>Record assistant response in history.</li>
     *   <li>Return full {@link QueryResponseDto}.</li>
     * </ol>
     *
     * @param request the query request
     * @return structured query result with suggestions
     */
    @Operation(
        summary = "Execute a natural-language database query",
        description = "Processes the query through Gemini intent detection, " +
                      "routes to the appropriate tool, and returns structured results " +
                      "with AI-generated follow-up suggestions."
    )
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Query result"),
        @ApiResponse(responseCode = "400", description = "Validation error",
            content = @Content(schema = @Schema(implementation = ErrorResponseDto.class))),
        @ApiResponse(responseCode = "404", description = "Connection not found",
            content = @Content(schema = @Schema(implementation = ErrorResponseDto.class))),
        @ApiResponse(responseCode = "422", description = "Query execution error",
            content = @Content(schema = @Schema(implementation = ErrorResponseDto.class)))
    })
    @PostMapping
    public ResponseEntity<QueryResponseDto> query(
        @Valid @RequestBody QueryRequestDto request
    ) {
        // 1. Record user message
        conversationService.addMessage(request.sessionId(),
            ConversationMessage.user(request.query()));

        // 2. Detect intent (pass null to use stored history)
        IntentResult intent = intentService.detectIntent(
            request.query(), request.sessionId(), null);

        // 3. Clarification required?
        if (!intent.isRoutable()) {
            String clarQ = intent.clarificationQuestion();
            conversationService.addMessage(request.sessionId(),
                ConversationMessage.assistant(clarQ != null ? clarQ : "(clarification needed)"));
            return ResponseEntity.ok(QueryResponseDto.clarify(request.sessionId(), clarQ));
        }

        // 4. Execute tool
        ToolResult result = toolRouter.route(intent, request.sessionId());

        // 5. Generate suggestions (async-style: use empty list on failure)
        List<String> suggestions = List.of();
        try {
            if (result.success() && result.data() != null) {
                ConnectionProfile profile = profileManager
                    .requireActiveProfile(request.sessionId());
                suggestions = suggestionService.suggest(result.data(), profile);
            }
        } catch (Exception ignored) {
            // Suggestion failure must never break the main response
        }

        // 6. Record assistant response
        String assistantMsg = result.success()
            ? (result.explanation() != null ? result.explanation() : "Done.")
            : "Error: " + result.error();
        conversationService.addMessage(request.sessionId(),
            ConversationMessage.assistant(assistantMsg));

        // 7. Build response
        QueryResponseDto response = new QueryResponseDto(
            request.sessionId(),
            request.sessionId(),     // conversationId
            intent.toolName(),
            result.explanation(),
            result.data(),
            suggestions,
            false, null
        );
        return ResponseEntity.ok(response);
    }

    // ── History ───────────────────────────────────────────────────────────────

    /**
     * Returns the conversation history for a session.
     *
     * @param sessionId the session identifier
     * @return ordered list of conversation messages
     */
    @Operation(summary = "Get conversation history for a session")
    @ApiResponse(responseCode = "200", description = "Conversation history")
    @GetMapping("/history/{sessionId}")
    public ResponseEntity<List<ConversationMessage>> getHistory(
        @Parameter(description = "Session identifier")
        @PathVariable @NotBlank String sessionId
    ) {
        return ResponseEntity.ok(conversationService.getHistory(sessionId));
    }

    /**
     * Clears the conversation history for a session.
     *
     * @param sessionId the session to clear
     * @return 204 No Content
     */
    @Operation(summary = "Clear conversation history for a session")
    @ApiResponse(responseCode = "204", description = "History cleared")
    @DeleteMapping("/history/{sessionId}")
    public ResponseEntity<Void> clearHistory(
        @PathVariable @NotBlank String sessionId
    ) {
        conversationService.clearSession(sessionId);
        return ResponseEntity.noContent().build();
    }

    // ── Suggestions ───────────────────────────────────────────────────────────

    /**
     * Generates follow-up query suggestions based on session context.
     *
     * @param sessionId the session identifier
     * @return list of 1-4 natural-language suggestions
     */
    @Operation(summary = "Get follow-up query suggestions for a session")
    @ApiResponse(responseCode = "200", description = "Suggestions list")
    @GetMapping("/suggestions")
    public ResponseEntity<List<String>> getSuggestions(
        @Parameter(description = "Session identifier")
        @RequestParam @NotBlank String sessionId
    ) {
        try {
            ConnectionProfile profile = profileManager.requireActiveProfile(sessionId);
            // Use the last message as context (suggestions are best-effort)
            List<String> suggestions = suggestionService.suggest(null, profile);
            return ResponseEntity.ok(suggestions);
        } catch (Exception e) {
            return ResponseEntity.ok(List.of(
                "Show me the available tables",
                "Describe the schema",
                "What databases are connected?",
                "Run a sample query"
            ));
        }
    }

    // ── Autocomplete ──────────────────────────────────────────────────────────

    /**
     * Returns real-time autocomplete suggestions for a partial query.
     *
     * @param sessionId    the session identifier
     * @param partialQuery the partial natural-language query typed so far
     * @return list of complete query suggestions (prefix match + Gemini)
     */
    @Operation(summary = "Get query autocomplete suggestions as user types")
    @ApiResponse(responseCode = "200", description = "Autocomplete suggestions")
    @GetMapping("/autocomplete")
    public ResponseEntity<List<String>> autocomplete(
        @Parameter(description = "Session identifier")
        @RequestParam @NotBlank String sessionId,
        @Parameter(description = "Partial query string", example = "show me all")
        @RequestParam(defaultValue = "") String partial
    ) {
        if (partial.isBlank()) return ResponseEntity.ok(List.of());
        return ResponseEntity.ok(autoCompleteService.autocomplete(partial, sessionId));
    }
}
