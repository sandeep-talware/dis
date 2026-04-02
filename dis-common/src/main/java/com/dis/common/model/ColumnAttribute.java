package com.dis.common.model;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;

/**
 * Immutable record describing the metadata of a single column within a
 * database table or view.
 *
 * <p>Populated by the {@code GET_ATTRIBUTES} tool using JDBC
 * {@code DatabaseMetaData.getColumns()} and supplementary queries for
 * PK / FK information.
 *
 * @param columnName        Column name as defined in the database.
 * @param dataType          Database-native data type string
 *                          (e.g. {@code "VARCHAR2(200)"}, {@code "NUMERIC(10,2)"}).
 * @param ordinalPosition   1-based position of this column in the table definition.
 * @param nullable          {@code true} if the column accepts {@code NULL} values.
 * @param primaryKey        {@code true} if this column is part of the primary key.
 * @param foreignKey        {@code true} if this column is a foreign key reference.
 * @param referencedTable   Name of the table this FK references; {@code null} if not an FK.
 * @param referencedColumn  Name of the column in the referenced table; {@code null} if not an FK.
 * @param charMaxLength     Maximum character length for string types; {@code null} for non-string types.
 * @param numericPrecision  Numeric precision for numeric types; {@code null} for non-numeric types.
 * @param defaultValue      Column default expression or literal; {@code null} if none defined.
 *
 * @since 1.0.0
 */
public record ColumnAttribute(

    @NotBlank(message = "columnName must not be blank")
    String columnName,

    @NotBlank(message = "dataType must not be blank")
    String dataType,

    @Min(value = 1, message = "ordinalPosition must be >= 1")
    int ordinalPosition,

    boolean nullable,
    boolean primaryKey,
    boolean foreignKey,

    String referencedTable,    // null when foreignKey == false
    String referencedColumn,   // null when foreignKey == false

    Integer charMaxLength,     // null for non-character types
    Integer numericPrecision,  // null for non-numeric types

    String defaultValue        // null when no default is defined

) {

    /**
     * Compact constructor — validates mandatory string fields.
     */
    public ColumnAttribute {
        if (columnName == null || columnName.isBlank())
            throw new IllegalArgumentException("columnName must not be blank");
        if (dataType == null || dataType.isBlank())
            throw new IllegalArgumentException("dataType must not be blank");
        if (ordinalPosition < 1)
            throw new IllegalArgumentException("ordinalPosition must be >= 1, got: " + ordinalPosition);
        // FK consistency — referenced fields must both be set or both null
        if (foreignKey && (referencedTable == null || referencedColumn == null)) {
            throw new IllegalArgumentException(
                "referencedTable and referencedColumn must be set when foreignKey=true");
        }
    }

    /**
     * Returns {@code true} if this column has a default value defined.
     *
     * @return {@code true} when {@code defaultValue} is non-null and non-blank
     */
    public boolean hasDefault() {
        return defaultValue != null && !defaultValue.isBlank();
    }

    /**
     * Returns a concise type summary including precision/length if available.
     * Examples: {@code "VARCHAR(255)"}, {@code "NUMERIC(10,2)"}, {@code "DATE"}.
     *
     * @return formatted type summary
     */
    public String typeSummary() {
        if (charMaxLength != null) return dataType + "(" + charMaxLength + ")";
        if (numericPrecision != null) return dataType + "(" + numericPrecision + ")";
        return dataType;
    }
}
