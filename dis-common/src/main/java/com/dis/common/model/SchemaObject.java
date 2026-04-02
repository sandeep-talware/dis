package com.dis.common.model;

import jakarta.validation.constraints.NotBlank;
//import jakarta.validation.constraints.NotNull;

import java.util.Collections;
import java.util.Map;

/**
 * Immutable representation of a database schema object such as a table,
 * view, index, sequence, or stored procedure.
 *
 * <p>
 * Populated by the {@code GET_OBJECTS} tool by querying the database
 * system catalogue ({@code information_schema}, {@code ALL_OBJECTS}, etc.).
 *
 * @param name       Object name as stored in the database (case may vary by
 *                   engine).
 * @param type       Object type: {@code TABLE}, {@code VIEW}, {@code INDEX},
 *                   {@code SEQUENCE}, {@code PROCEDURE}, {@code FUNCTION}, etc.
 * @param schema     Schema or owner name that contains this object.
 * @param remarks    Optional comment or description from the database
 *                   catalogue.
 *                   May be {@code null} if the database stores no comment.
 * @param properties Additional engine-specific metadata (e.g. tablespace,
 *                   partitioned,
 *                   row format). Never {@code null}; empty map when not
 *                   applicable.
 *
 * @since 1.0.0
 */
public record SchemaObject(

        @NotBlank(message = "SchemaObject name must not be blank") String name,

        @NotBlank(message = "SchemaObject type must not be blank") String type,

        @NotBlank(message = "SchemaObject schema must not be blank") String schema,

        String remarks, // nullable

        Map<String, String> properties // unmodifiable; never null after construction

) {

    /**
     * Compact constructor — wraps {@code properties} as unmodifiable and validates
     * mandatory string fields.
     */
    public SchemaObject {
        if (name == null || name.isBlank())
            throw new IllegalArgumentException("SchemaObject name must not be blank");
        if (type == null || type.isBlank())
            throw new IllegalArgumentException("SchemaObject type must not be blank");
        if (schema == null || schema.isBlank())
            throw new IllegalArgumentException("SchemaObject schema must not be blank");
        properties = (properties != null) ? Collections.unmodifiableMap(properties) : Collections.emptyMap();
    }

    /**
     * Returns {@code true} if this object is a base table (not a view or index).
     *
     * @return {@code true} when {@code type} equals {@code "TABLE"}
     *         (case-insensitive)
     */
    public boolean isTable() {
        return "TABLE".equalsIgnoreCase(type);
    }

    /**
     * Returns {@code true} if this object is a view.
     *
     * @return {@code true} when {@code type} equals {@code "VIEW"}
     *         (case-insensitive)
     */
    public boolean isView() {
        return "VIEW".equalsIgnoreCase(type);
    }

    /**
     * Returns the fully-qualified name as {@code schema.name}.
     *
     * @return qualified object name
     */
    public String qualifiedName() {
        return schema + "." + name;
    }
}
