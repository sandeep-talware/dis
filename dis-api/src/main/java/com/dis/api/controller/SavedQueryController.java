package com.dis.api.controller;

import com.dis.api.dto.ErrorResponseDto;
import com.dis.api.dto.QueryResponseDto;
import com.dis.api.dto.SavedQueryDto;
import com.dis.common.model.SavedQuery;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.*;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.TypedQuery;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * REST controller for saved query management.
 *
 * <p>Allows users to bookmark frequently used queries by name,
 * list and retrieve saved queries, and re-execute them directly.
 *
 * <p>Persistence is backed by the H2 embedded database via JPA.
 *
 * @since 1.0.0
 */
@RestController
@RequestMapping("/api/saved-queries")
@Validated
@Tag(name = "Saved Queries", description = "Save, list, and re-execute named queries")
public class SavedQueryController {

    @PersistenceContext
    private EntityManager em;

    private final QueryController queryController;

    public SavedQueryController(QueryController queryController) {
        this.queryController = queryController;
    }

    // ── Create ────────────────────────────────────────────────────────────────

    /**
     * Saves a named query to H2 for later retrieval and re-execution.
     *
     * @param dto the saved query details
     * @return the created entity
     */
    @Operation(summary = "Save a named query for later re-use")
    @ApiResponses({
        @ApiResponse(responseCode = "201", description = "Saved query created"),
        @ApiResponse(responseCode = "400", description = "Validation error",
            content = @Content(schema = @Schema(implementation = ErrorResponseDto.class)))
    })
    @PostMapping
    @Transactional
    public ResponseEntity<SavedQuery> create(@Valid @RequestBody SavedQueryDto dto) {
        SavedQuery entity = SavedQuery.builder()
            .name(dto.name())
            .description(dto.description())
            .naturalLanguageQuery(dto.naturalLanguageQuery())
            .generatedSql(dto.generatedSql())
            .connectionId(dto.connectionId())
            .tags(dto.tags())
            .build();
        em.persist(entity);
        return ResponseEntity.status(201).body(entity);
    }

    // ── List ──────────────────────────────────────────────────────────────────

    /**
     * Lists all saved queries, ordered by usage count descending.
     *
     * @param connectionId optional filter by connection ID
     * @return list of saved queries
     */
    @Operation(summary = "List all saved queries (sorted by usage)")
    @ApiResponse(responseCode = "200", description = "Saved query list")
    @GetMapping
    @Transactional(readOnly = true)
    public ResponseEntity<List<SavedQuery>> listAll(
        @Parameter(description = "Filter by connection ID (optional)")
        @RequestParam(required = false) String connectionId
    ) {
        TypedQuery<SavedQuery> q;
        if (connectionId != null && !connectionId.isBlank()) {
            q = em.createQuery(
                "SELECT s FROM SavedQuery s WHERE s.connectionId = :cid " +
                "ORDER BY s.usageCount DESC, s.createdAt DESC", SavedQuery.class);
            q.setParameter("cid", connectionId);
        } else {
            q = em.createQuery(
                "SELECT s FROM SavedQuery s ORDER BY s.usageCount DESC, s.createdAt DESC",
                SavedQuery.class);
        }
        return ResponseEntity.ok(q.getResultList());
    }

    // ── Get One ───────────────────────────────────────────────────────────────

    /**
     * Retrieves a specific saved query by its numeric ID.
     *
     * @param id the saved query ID
     * @return saved query entity
     */
    @Operation(summary = "Get a saved query by ID")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Saved query"),
        @ApiResponse(responseCode = "404", description = "Not found",
            content = @Content(schema = @Schema(implementation = ErrorResponseDto.class)))
    })
    @GetMapping("/{id}")
    @Transactional(readOnly = true)
    public ResponseEntity<SavedQuery> getOne(
        @Parameter(description = "Saved query numeric ID")
        @PathVariable Long id
    ) {
        SavedQuery entity = em.find(SavedQuery.class, id);
        if (entity == null) return ResponseEntity.notFound().build();
        return ResponseEntity.ok(entity);
    }

    // ── Delete ────────────────────────────────────────────────────────────────

    /**
     * Deletes a saved query.
     *
     * @param id the saved query ID
     * @return 204 No Content
     */
    @Operation(summary = "Delete a saved query")
    @ApiResponses({
        @ApiResponse(responseCode = "204", description = "Deleted"),
        @ApiResponse(responseCode = "404", description = "Not found",
            content = @Content(schema = @Schema(implementation = ErrorResponseDto.class)))
    })
    @DeleteMapping("/{id}")
    @Transactional
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        SavedQuery entity = em.find(SavedQuery.class, id);
        if (entity == null) return ResponseEntity.notFound().build();
        em.remove(entity);
        return ResponseEntity.noContent().build();
    }

    // ── Re-execute ────────────────────────────────────────────────────────────

    /**
     * Re-executes a saved query for a given session.
     *
     * <p>Increments the usage counter and delegates to {@link QueryController}
     * for the full AI query pipeline.
     *
     * @param id     the saved query ID
     * @param body   map containing {@code sessionId}
     * @return query result (same structure as POST /api/query)
     */
    @Operation(
        summary = "Re-execute a saved query for a session",
        description = "Runs the saved natural-language query through the full AI pipeline " +
                      "and increments the usage counter."
    )
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Query result"),
        @ApiResponse(responseCode = "404", description = "Saved query not found",
            content = @Content(schema = @Schema(implementation = ErrorResponseDto.class)))
    })
    @PostMapping("/{id}/execute")
    @Transactional
    public ResponseEntity<QueryResponseDto> execute(
        @PathVariable Long id,
        @RequestBody Map<String, String> body
    ) {
        SavedQuery entity = em.find(SavedQuery.class, id);
        if (entity == null) return ResponseEntity.notFound().build();

        String sessionId = body.getOrDefault("sessionId", "default-session");

        // Increment usage counter
        entity.recordUsage();
        em.merge(entity);

        // Delegate to QueryController
        com.dis.api.dto.QueryRequestDto request = new com.dis.api.dto.QueryRequestDto(
            sessionId,
            entity.getNaturalLanguageQuery(),
            entity.getConnectionId()
        );
        return queryController.query(request);
    }
}
