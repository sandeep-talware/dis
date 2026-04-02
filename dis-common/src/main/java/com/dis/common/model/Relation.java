package com.dis.common.model;

import jakarta.validation.constraints.NotBlank;

/**
 * Immutable record describing a referential-integrity relationship between
 * two columns in a database schema.
 *
 * <p>Populated by the {@code GET_RELATIONS} tool using JDBC
 * {@code DatabaseMetaData.getImportedKeys()} and
 * {@code DatabaseMetaData.getExportedKeys()} calls.
 *
 * <p>Supported relation types:
 * <ul>
 *   <li>{@code "FK"} — Foreign Key constraint</li>
 *   <li>{@code "PK"} — Primary Key (self-referential, fromTable == toTable)</li>
 *   <li>{@code "UK"} — Unique Key constraint</li>
 * </ul>
 *
 * @param constraintName  Database-assigned name of the constraint
 *                        (e.g. {@code "FK_ORDER_CUSTOMER"}).
 * @param fromTable       Name of the child/referencing table.
 * @param fromColumn      Name of the column in {@code fromTable} that holds the FK value.
 * @param toTable         Name of the parent/referenced table.
 * @param toColumn        Name of the column in {@code toTable} that is referenced
 *                        (typically the PK column).
 * @param relationType    Constraint type: {@code "FK"}, {@code "PK"}, or {@code "UK"}.
 *
 * @since 1.0.0
 */
public record Relation(

    @NotBlank(message = "constraintName must not be blank")
    String constraintName,

    @NotBlank(message = "fromTable must not be blank")
    String fromTable,

    @NotBlank(message = "fromColumn must not be blank")
    String fromColumn,

    @NotBlank(message = "toTable must not be blank")
    String toTable,

    @NotBlank(message = "toColumn must not be blank")
    String toColumn,

    @NotBlank(message = "relationType must not be blank")
    String relationType   // "FK" | "PK" | "UK"

) {

    /** Allowed relation type constants. */
    public static final String TYPE_FK = "FK";
    public static final String TYPE_PK = "PK";
    public static final String TYPE_UK = "UK";

    /**
     * Compact constructor — validates mandatory fields and ensures
     * {@code relationType} is one of the supported values.
     */
    public Relation {
        requireNonBlank(constraintName, "constraintName");
        requireNonBlank(fromTable,      "fromTable");
        requireNonBlank(fromColumn,     "fromColumn");
        requireNonBlank(toTable,        "toTable");
        requireNonBlank(toColumn,       "toColumn");
        requireNonBlank(relationType,   "relationType");
        if (!TYPE_FK.equals(relationType)
            && !TYPE_PK.equals(relationType)
            && !TYPE_UK.equals(relationType)) {
            throw new IllegalArgumentException(
                "relationType must be one of FK, PK, UK — got: '" + relationType + "'");
        }
    }

    // ── Convenience ─────────────────────────────────────────────────────────

    /**
     * Returns {@code true} if this is a foreign-key relationship.
     *
     * @return {@code true} for FK constraints
     */
    public boolean isForeignKey() { return TYPE_FK.equals(relationType); }

    /**
     * Returns {@code true} if this is a primary-key constraint.
     *
     * @return {@code true} for PK constraints
     */
    public boolean isPrimaryKey() { return TYPE_PK.equals(relationType); }

    /**
     * Returns {@code true} if this is a unique-key constraint.
     *
     * @return {@code true} for UK constraints
     */
    public boolean isUniqueKey() { return TYPE_UK.equals(relationType); }

    /**
     * Returns a human-readable description, e.g.
     * {@code "FK: orders.customer_id → customers.id"}.
     *
     * @return readable description
     */
    public String describe() {
        return "%s: %s.%s → %s.%s".formatted(relationType, fromTable, fromColumn, toTable, toColumn);
    }

    // ── Private Helpers ─────────────────────────────────────────────────────

    private static void requireNonBlank(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Field '" + field + "' must not be blank");
        }
    }
}
