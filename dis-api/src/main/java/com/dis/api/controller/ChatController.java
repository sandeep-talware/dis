package com.dis.api.controller;
import com.dis.ai.engine.IntentEngine;
import com.dis.ai.router.ToolRouter;
import com.dis.common.model.IntentResult;
import com.dis.config.profile.ProfileManager;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.util.Map;
/** POST /api/v1/chat — parse intent -> route to tool -> return result */
@Slf4j
@RestController
@RequestMapping("/api/v1/chat")
@RequiredArgsConstructor
@Tag(name = "Chat", description = "AI-powered natural language query interface")
public class ChatController {
    private final IntentEngine intentEngine;
    private final ToolRouter toolRouter;
    private final ProfileManager profileManager;
    public record ChatRequest(@NotBlank String message, String connectionId) {}
    @Operation(summary = "Send a natural language message to the AI engine")
    @PostMapping
    public ResponseEntity<Map<String, Object>> chat(@Valid @RequestBody ChatRequest request) {
        var connection = profileManager.getActive();
        String ctx = "Database: " + connection.name() + " (" + connection.dbType() + ")";
        IntentResult intent = intentEngine.parse(request.message(), ctx);
        Object result = toolRouter.route(intent, connection);
        return ResponseEntity.ok(Map.of("intent", intent, "result", result, "toolName", intent.toolName(), "confidence", intent.confidence()));
    }
}
