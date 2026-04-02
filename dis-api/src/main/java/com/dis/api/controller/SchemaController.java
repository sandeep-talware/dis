package com.dis.api.controller;

import com.dis.adapter.api.DatabaseAdapter;
import com.dis.adapter.api.DatabaseAdapterFactory;
import com.dis.adapter.model.DatabaseMetadataResult;
import com.dis.common.exception.ConfigurationException;
import com.dis.common.model.ColumnAttribute;
import com.dis.common.model.ConnectionProfile;
import com.dis.common.model.Relation;
import com.dis.common.model.SchemaObject;
import com.dis.config.manager.ConnectionProfileManager;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.*;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * REST controller for schema metadata inspection.
 *
 * <p>Delegates to the {@link DatabaseAdapterFactory} to obtain a
 * {@link DatabaseAdapter} for the requested connection, then calls
 * the appropriate adapter method.
 *
 * <p>No caching is applied here — the adapter layer may maintain its
 * own schema cache if required.
 *
 * @since 1.0.0
 */
@RestController
@RequestMapping("/api/schema")
@Validated
@Tag(name = "Schema", description = "Database schema metadata inspection")
public class SchemaController {

    private final DatabaseAdapterFactory   adapterFactory;
    private final ConnectionProfileManager profileManager;

    public SchemaController(
        DatabaseAdapterFactory   adapterFactory,
        ConnectionProfileManager profileManager
    ) {
        this.adapterFactory  = adapterFactory;
        this.profileManager  = profileManager;
    }

    // ── Objects ───────────────────────────────────────────────────────────────

    /**
     * Lists all schema objects (tables, views, indexes) visible to the
     * connected user.
     *
     * @param connectionId the connection profile ID
     * @param schema       optional schema/owner filter
     * @return list of schema objects
     */
    @Operation(summary = "List schema objects (tables, views, indexes)")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Object list"),
        @ApiResponse(responseCode = "404", description = "Connection not found",
            content = @Content(schema = @Schema(implementation = com.dis.api.dto.ErrorResponseDto.class)))
    })
    @GetMapping("/{connectionId}/objects")
    public ResponseEntity<List<SchemaObject>> listObjects(
        @Parameter(description = "Connection profile ID")
        @PathVariable @NotBlank String connectionId,
        @Parameter(description = "Schema/owner name filter (optional)")
        @RequestParam(required = false) String schema
    ) {
        DatabaseAdapter adapter = resolveAdapter(connectionId);
        return ResponseEntity.ok(adapter.getObjects(schema));
    }

    // ── Attributes ────────────────────────────────────────────────────────────

    /**
     * Returns column-level metadata for a specific table or view.
     *
     * @param connectionId the connection profile ID
     * @param objectName   table or view name
     * @param schema       optional schema/owner
     * @return list of column attributes (with PK/FK flags)
     */
    @Operation(summary = "Describe columns of a table or view")
    @ApiResponse(responseCode = "200", description = "Column attributes")
    @GetMapping("/{connectionId}/objects/{objectName}/attributes")
    public ResponseEntity<List<ColumnAttribute>> getAttributes(
        @PathVariable @NotBlank String connectionId,
        @Parameter(description = "Table or view name")
        @PathVariable @NotBlank String objectName,
        @RequestParam(required = false) String schema
    ) {
        DatabaseAdapter adapter = resolveAdapter(connectionId);
        return ResponseEntity.ok(adapter.getAttributes(schema, objectName));
    }

    // ── Relations ─────────────────────────────────────────────────────────────

    /**
     * Returns all FK, PK, and UK relationships for a table.
     *
     * @param connectionId the connection profile ID
     * @param objectName   table name
     * @param schema       optional schema/owner
     * @return list of constraint relationships
     */
    @Operation(summary = "Get foreign key, primary key, and unique constraints for a table")
    @ApiResponse(responseCode = "200", description = "Relation list")
    @GetMapping("/{connectionId}/objects/{objectName}/relations")
    public ResponseEntity<List<Relation>> getRelations(
        @PathVariable @NotBlank String connectionId,
        @PathVariable @NotBlank String objectName,
        @RequestParam(required = false) String schema
    ) {
        DatabaseAdapter adapter = resolveAdapter(connectionId);
        return ResponseEntity.ok(adapter.getRelations(schema, objectName));
    }

    // ── Sample Values ─────────────────────────────────────────────────────────

    /**
     * Returns distinct sample values from a column.
     *
     * @param connectionId the connection profile ID
     * @param objectName   table name
     * @param column       column name
     * @param schema       optional schema/owner
     * @param limit        max values to return (default 20, max 500)
     * @return list of distinct values (may include {@code null})
     */
    @Operation(summary = "Get distinct sample values from a column")
    @ApiResponse(responseCode = "200", description = "Sample values")
    @GetMapping("/{connectionId}/objects/{objectName}/values/{column}")
    public ResponseEntity<List<Object>> getValues(
        @PathVariable @NotBlank String connectionId,
        @PathVariable @NotBlank String objectName,
        @PathVariable @NotBlank String column,
        @RequestParam(required = false) String schema,
        @RequestParam(defaultValue = "20") @Min(1) @Max(500) int limit
    ) {
        DatabaseAdapter adapter = resolveAdapter(connectionId);
        return ResponseEntity.ok(adapter.getValues(schema, objectName, column, limit));
    }

    // ── Metadata ──────────────────────────────────────────────────────────────

    /**
     * Returns database-level metadata: product name, version, driver info,
     * available schemas, and connection properties.
     *
     * @param connectionId the connection profile ID
     * @return database metadata
     */
    @Operation(summary = "Get database-level metadata (product, version, schemas)")
    @ApiResponse(responseCode = "200", description = "Database metadata")
    @GetMapping("/{connectionId}/metadata")
    public ResponseEntity<DatabaseMetadataResult> getMetadata(
        @PathVariable @NotBlank String connectionId
    ) {
        DatabaseAdapter adapter = resolveAdapter(connectionId);
        return ResponseEntity.ok(adapter.getMetadata());
    }

    // ── Private Helpers ───────────────────────────────────────────────────────

    /**
     * Resolves a {@link DatabaseAdapter} for the given connection ID.
     *
     * <p>Looks up the profile in all indexed YAML files and creates (or
     * retrieves the cached) adapter via the factory.
     *
     * @param connectionId the profile ID
     * @return ready-to-use adapter
     * @throws ConfigurationException if the profile is not found
     */
    private DatabaseAdapter resolveAdapter(String connectionId) {
        ConnectionProfile profile = profileManager.listAllProfiles().stream()
            .filter(s -> s.id().equals(connectionId))
            .findFirst()
            .map(summary -> profileManager.activateProfile("schema-controller", summary.id()))
            .orElseThrow(() -> new com.dis.common.exception.ConnectionNotFoundException(connectionId));
        return adapterFactory.create(profile);
    }
}
