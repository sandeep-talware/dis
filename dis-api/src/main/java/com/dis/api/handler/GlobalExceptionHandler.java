package com.dis.api.handler;

import com.dis.api.dto.ErrorResponseDto;
import com.dis.common.exception.*;
import com.dis.tools.exception.ToolExecutionException;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.*;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.context.request.WebRequest;

import java.util.stream.Collectors;

/**
 * Centralised REST exception handler.
 *
 * <p>Translates every thrown exception into a structured {@link ErrorResponseDto}
 * with a deterministic HTTP status code.  Stack traces are logged server-side
 * but never exposed to clients.
 *
 * <h2>Status code mapping</h2>
 * <table border="1">
 * <tr><th>Exception</th><th>HTTP Status</th><th>Error Code</th></tr>
 * <tr><td>{@link ConnectionNotFoundException}</td><td>404</td><td>CONNECTION_NOT_FOUND</td></tr>
 * <tr><td>{@link ToolNotFoundException}</td><td>404</td><td>TOOL_NOT_FOUND</td></tr>
 * <tr><td>{@link QueryExecutionException}</td><td>422</td><td>QUERY_EXECUTION_ERROR</td></tr>
 * <tr><td>{@link ConfigurationException}</td><td>400</td><td>CONFIGURATION_ERROR</td></tr>
 * <tr><td>{@link MigrationException}</td><td>500</td><td>MIGRATION_ERROR</td></tr>
 * <tr><td>{@link ToolExecutionException}</td><td>422</td><td>TOOL_EXECUTION_ERROR</td></tr>
 * <tr><td>{@link MethodArgumentNotValidException}</td><td>400</td><td>VALIDATION_ERROR</td></tr>
 * <tr><td>{@link Exception} (fallback)</td><td>500</td><td>INTERNAL_ERROR</td></tr>
 * </table>
 *
 * @since 1.0.0
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    // ── 404 Not Found ─────────────────────────────────────────────────────────

    /**
     * Handles {@link ConnectionNotFoundException} — thrown when a requested
     * connection profile ID does not exist in the registry.
     */
    @ExceptionHandler(ConnectionNotFoundException.class)
    public ResponseEntity<ErrorResponseDto> handleConnectionNotFound(
        ConnectionNotFoundException ex, HttpServletRequest request
    ) {
        log.debug("ConnectionNotFoundException: {}", ex.getMessage());
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
            .body(ErrorResponseDto.of(404, "CONNECTION_NOT_FOUND", ex.getMessage(), request.getRequestURI()));
    }

    /**
     * Handles {@link ToolNotFoundException} — thrown when an AI intent references
     * a tool name that is not registered in the {@link com.dis.tools.registry.ToolRegistry}.
     */
    @ExceptionHandler(ToolNotFoundException.class)
    public ResponseEntity<ErrorResponseDto> handleToolNotFound(
        ToolNotFoundException ex, HttpServletRequest request
    ) {
        log.debug("ToolNotFoundException: {}", ex.getMessage());
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
            .body(ErrorResponseDto.of(404, "TOOL_NOT_FOUND", ex.getMessage(), request.getRequestURI()));
    }

    // ── 400 Bad Request ───────────────────────────────────────────────────────

    /**
     * Handles {@link ConfigurationException} — thrown when YAML profiles are
     * malformed, encryption keys are missing, or configuration is invalid.
     */
    @ExceptionHandler(ConfigurationException.class)
    public ResponseEntity<ErrorResponseDto> handleConfiguration(
        ConfigurationException ex, HttpServletRequest request
    ) {
        log.warn("ConfigurationException: {}", ex.getMessage());
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
            .body(ErrorResponseDto.of(400, "CONFIGURATION_ERROR", ex.getMessage(), request.getRequestURI()));
    }

    /**
     * Handles {@link MethodArgumentNotValidException} — thrown by Spring when
     * {@code @Valid} annotations detect constraint violations in request bodies.
     *
     * <p>All field validation errors are concatenated into a single message for
     * clarity (e.g. {@code "sessionId: must not be blank; query: size must be ≤ 2000"}).
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponseDto> handleValidation(
        MethodArgumentNotValidException ex, HttpServletRequest request
    ) {
        String details = ex.getBindingResult().getFieldErrors().stream()
            .map(FieldError::getDefaultMessage)
            .collect(Collectors.joining("; "));
        log.debug("Validation error on {}: {}", request.getRequestURI(), details);
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
            .body(ErrorResponseDto.of(400, "VALIDATION_ERROR",
                "Request validation failed: " + details, request.getRequestURI()));
    }

    // ── 422 Unprocessable Entity ──────────────────────────────────────────────

    /**
     * Handles {@link QueryExecutionException} — thrown when a SQL query fails at
     * the JDBC layer or result mapping fails.
     */
    @ExceptionHandler(QueryExecutionException.class)
    public ResponseEntity<ErrorResponseDto> handleQueryExecution(
        QueryExecutionException ex, HttpServletRequest request
    ) {
        log.warn("QueryExecutionException for query '{}': {}",
            ex.getFailedSql() != null ? truncate(ex.getFailedSql(), 100) : "(no SQL)", ex.getMessage());
        return ResponseEntity.status(HttpStatus.UNPROCESSABLE_ENTITY)
            .body(ErrorResponseDto.of(422, "QUERY_EXECUTION_ERROR", ex.getMessage(), request.getRequestURI()));
    }

    /**
     * Handles {@link ToolExecutionException} — thrown by tool implementations
     * when they encounter an unrecoverable error.
     */
    @ExceptionHandler(ToolExecutionException.class)
    public ResponseEntity<ErrorResponseDto> handleToolExecution(
        ToolExecutionException ex, HttpServletRequest request
    ) {
        log.warn("ToolExecutionException [tool={}]: {}", ex.getToolName(), ex.getMessage());
        String message = ex.getToolName() != null
            ? "Tool '" + ex.getToolName() + "' failed: " + ex.getMessage()
            : ex.getMessage();
        return ResponseEntity.status(HttpStatus.UNPROCESSABLE_ENTITY)
            .body(ErrorResponseDto.of(422, "TOOL_EXECUTION_ERROR", message, request.getRequestURI()));
    }

    // ── 500 Internal Server Error ─────────────────────────────────────────────

    /**
     * Handles {@link MigrationException} — thrown when the migration pipeline
     * encounters a non-recoverable failure.
     */
    @ExceptionHandler(MigrationException.class)
    public ResponseEntity<ErrorResponseDto> handleMigration(
        MigrationException ex, HttpServletRequest request
    ) {
        log.error("MigrationException: {}", ex.getMessage(), ex);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
            .body(ErrorResponseDto.of(500, "MIGRATION_ERROR",
                "Migration failed: " + ex.getMessage(), request.getRequestURI()));
    }

    /**
     * Handles {@link DisException} — base class catch-all for any DIS exception
     * that does not have a more specific handler above.
     */
    @ExceptionHandler(DisException.class)
    public ResponseEntity<ErrorResponseDto> handleDis(
        DisException ex, HttpServletRequest request
    ) {
        log.error("Unhandled DisException [{}]: {}", ex.getErrorCode(), ex.getMessage(), ex);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
            .body(ErrorResponseDto.of(500, ex.getErrorCode(),
                ex.getMessage(), request.getRequestURI()));
    }

    /**
     * Fallback handler for any unexpected exception.
     * The actual exception details are NOT sent to the client to prevent
     * information leakage — they are logged with the traceId for correlation.
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponseDto> handleGeneric(
        Exception ex, HttpServletRequest request
    ) {
        log.error("Unhandled exception on {}: {}", request.getRequestURI(), ex.getMessage(), ex);
        ErrorResponseDto body = ErrorResponseDto.of(500, "INTERNAL_ERROR",
            "An unexpected error occurred. Check server logs for details.",
            request.getRequestURI());
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(body);
    }

    // ── Helper ────────────────────────────────────────────────────────────────

    private String truncate(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max) + "…";
    }
}
