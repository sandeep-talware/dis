package com.dis.api.controller;
import com.dis.common.model.ToolDescriptor;
import com.dis.tools.registry.ToolRegistry;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.util.Collection;
@RestController
@RequestMapping("/api/v1/tools")
@RequiredArgsConstructor
@Tag(name = "Tools", description = "Tool registry — AI-routable tools")
public class ToolsController {
    private final ToolRegistry toolRegistry;
    @Operation(summary = "List all registered tools")
    @GetMapping
    public ResponseEntity<Collection<ToolDescriptor>> list() { return ResponseEntity.ok(toolRegistry.listDescriptors()); }
}
