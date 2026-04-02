package com.dis.api.controller;

import com.dis.ai.router.ToolRouter;
import com.dis.api.dto.ErrorResponseDto;
import com.dis.common.model.ConnectionProfile;
import com.dis.config.manager.ConnectionProfileManager;
import com.dis.tools.api.ToolResult;
import com.dis.tools.model.ToolSummary;
import com.dis.tools.registry.ToolRegistry;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.*;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * REST controller exposing the tool registry and direct tool execution.
 *
 * <p>The {@code POST /api/tools/execute} endpoint is intended for development
 * and testing — it bypasses the AI intent layer and calls a named tool directly
 * with an explicit parameter map.
 *
 * @since 1.0.0
 */
@RestController
@RequestMapping("/api/tools")
@Validated
@Tag(name = "Tools", description = "Tool registry and direct execution (dev/testing)")
public class ToolController {

    private final ToolRegistry             toolRegistry;
    private final ToolRouter               toolRouter;
    private final ConnectionProfileManager profileManager;

    public ToolController(
        ToolRegistry             toolRegistry,
        ToolRouter               toolRouter,
        ConnectionProfileManager profileManager
    ) {
        this.toolRegistry    = toolRegistry;
        this.toolRouter      = toolRouter;
        this.profileManager  = profileManager;
    }

    /**
     * Lists all registered tools with their parameter schemas.
     *
     * @return list of tool summaries sorted by name
     */
    @Operation(summary = "List all registered tools and their parameter schemas")
    @ApiResponse(responseCode = "200", description = "Tool list")
    @GetMapping
    public ResponseEntity<List<ToolSummary>> listTools() {
        return ResponseEntity.ok(toolRegistry.listTools());
    }

    /**
     * Executes a named tool directly with an explicit parameter map.
     *
     * <p><strong>Note:</strong> This endpoint bypasses AI intent detection and is
     * intended for integration testing and debugging.  In production, queries
     * should go through {@code POST /api/query}.
     *
     * @param body map containing {@code toolName}, {@code sessionId},
     *             {@code connectionId}, and {@code parameters}
     * @return tool execution result
     */
    @Operation(
        summary = "Execute a tool directly (bypasses AI — for testing)",
        description = "Execute any registered tool with explicit parameters. " +
                      "Requires a valid sessionId with an active connection."
    )
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Tool result"),
        @ApiResponse(responseCode = "404", description = "Tool or connection not found",
            content = @Content(schema = @Schema(implementation = ErrorResponseDto.class))),
        @ApiResponse(responseCode = "422", description = "Tool execution error",
            content = @Content(schema = @Schema(implementation = ErrorResponseDto.class)))
    })
    @PostMapping("/execute")
    public ResponseEntity<ToolResult> execute(
        @RequestBody Map<String, Object> body
    ) {
        String sessionId = String.valueOf(body.getOrDefault("sessionId", "test-session"));
        String toolName  = String.valueOf(body.getOrDefault("toolName", ""));
        if (toolName.isBlank()) {
            return ResponseEntity.badRequest().build();
        }
        // Build a minimal IntentResult for the router
        @SuppressWarnings("unchecked")
        Map<String, Object> params = body.containsKey("parameters")
            ? (Map<String, Object>) body.get("parameters")
            : Map.of();

        // Add connectionId to params if provided at top level
        if (body.containsKey("connectionId") && !params.containsKey("connectionId")) {
            params = new java.util.HashMap<>(params);
            params.put("connectionId", body.get("connectionId"));
        }

        com.dis.ai.model.IntentResult intent = com.dis.ai.model.IntentResult.routable(
            toolName, params, 1.0f,
            "Direct tool execution via /api/tools/execute", "(direct)"
        );

        ToolResult result = toolRouter.route(intent, sessionId);
        return ResponseEntity.ok(result);
    }
}
