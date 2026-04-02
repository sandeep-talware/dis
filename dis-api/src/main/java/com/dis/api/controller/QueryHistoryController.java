package com.dis.api.controller;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.util.List;
import java.util.Map;
@RestController
@RequestMapping("/api/v1/history")
@Tag(name = "Query History", description = "Query execution history and saved queries")
public class QueryHistoryController {
    @Operation(summary = "Get paginated query history")
    @GetMapping
    public ResponseEntity<Map<String, Object>> list(
        @RequestParam(defaultValue = "0")  int page,
        @RequestParam(defaultValue = "20") int size) {
        // TODO: inject QueryHistoryRepository (JPA) and return paged results
        return ResponseEntity.ok(Map.of("page", page, "size", size, "items", List.of()));
    }
    @Operation(summary = "Save a query from history")
    @PostMapping("/{id}/save")
    public ResponseEntity<Map<String, Object>> save(@PathVariable Long id, @RequestBody Map<String, String> body) {
        // TODO: persist to saved_query table
        return ResponseEntity.ok(Map.of("status","saved","id",id));
    }
}
