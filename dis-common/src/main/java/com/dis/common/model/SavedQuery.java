package com.dis.common.model;

import jakarta.persistence.*;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * JPA entity representing a named, reusable query saved by the user to H2.
 *
 * <p>Users can save any AI-generated or manually written query under a
 * descriptive name, optionally tag it, and re-run it later from the history
 * or saved-queries panel.  The {@code usageCount} field is incremented each
 * time the query is re-executed so the UI can surface popular queries.
 *
 * <p>Tags are stored as a JSON array column so they can be filtered server-side
 * without a join table.
 *
 * @since 1.0.0
 */
@Entity
@Table(name = "saved_query", indexes = {
    @Index(name = "idx_sq_connection_id", columnList = "connection_id"),
    @Index(name = "idx_sq_created_at",    columnList = "created_at DESC")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@ToString
public class SavedQuery {

    // ── Primary Key ─────────────────────────────────────────────────────────

    /**
     * Auto-incremented surrogate primary key.
     */
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", updatable = false, nullable = false)
    private Long id;

    // ── Core Fields ─────────────────────────────────────────────────────────

    /**
     * Short, descriptive name given by the user
     * (e.g. "Monthly Revenue by Region").
     */
    @NotBlank
    @Column(name = "name", nullable = false, length = 200)
    private String name;

    /**
     * Optional longer description explaining the query's purpose or context.
     */
    @Column(name = "description", columnDefinition = "TEXT")
    private String description;

    /**
     * The original natural-language question that produced this query.
     * Preserved so the AI can re-generate the SQL if the schema changes.
     */
    @NotBlank
    @Column(name = "natural_language_query", nullable = false, columnDefinition = "TEXT")
    private String naturalLanguageQuery;

    /**
     * The AI-generated (or manually edited) SQL statement that is executed
     * when this saved query is run.
     */
    @NotBlank
    @Column(name = "generated_sql", nullable = false, columnDefinition = "TEXT")
    private String generatedSql;

    /**
     * ID of the {@link ConnectionProfile} this query was originally written for.
     * The query may still work on other connections of the same engine type.
     */
    @NotBlank
    @Column(name = "connection_id", nullable = false, length = 100)
    private String connectionId;

    // ── Categorisation ───────────────────────────────────────────────────────

    /**
     * User-defined tags for categorisation and quick filtering.
     * Stored as a JSON array (e.g. {@code ["revenue","monthly","finance"]}).
     */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "tags", columnDefinition = "TEXT")
    @Builder.Default
    private List<String> tags = new ArrayList<>();

    // ── Audit / Usage ────────────────────────────────────────────────────────

    /**
     * Timestamp when this query was first saved.
     * Set at creation and never updated.
     */
    @NotNull
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    /**
     * Timestamp of the most recent update (name, description, SQL, or tags).
     */
    @Column(name = "updated_at")
    private Instant updatedAt;

    /**
     * Number of times this saved query has been re-executed.
     * Allows the UI to surface most-used queries prominently.
     */
    @Column(name = "usage_count", nullable = false)
    @Builder.Default
    private int usageCount = 0;

    // ── Lifecycle Callbacks ──────────────────────────────────────────────────

    /**
     * Initialises {@code createdAt} and {@code updatedAt} on first persist.
     */
    @PrePersist
    public void prePersist() {
        Instant now = Instant.now();
        this.createdAt = now;
        this.updatedAt = now;
    }

    /**
     * Updates {@code updatedAt} on every subsequent persist.
     */
    @PreUpdate
    public void preUpdate() {
        this.updatedAt = Instant.now();
    }

    // ── Business Methods ────────────────────────────────────────────────────

    /**
     * Increments the usage counter.
     * Called by the service layer each time this saved query is re-executed.
     */
    public void recordUsage() {
        this.usageCount++;
    }

    /**
     * Returns {@code true} if this query has at least one tag.
     *
     * @return {@code true} when the tags list is non-empty
     */
    public boolean hasTags() {
        return tags != null && !tags.isEmpty();
    }
}
