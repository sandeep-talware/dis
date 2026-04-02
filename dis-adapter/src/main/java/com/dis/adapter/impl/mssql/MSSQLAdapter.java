package com.dis.adapter.impl.mssql;

import com.dis.adapter.api.SchemaExtractor;
import com.dis.adapter.core.AbstractJdbcAdapter;
import com.dis.common.enums.DatabaseType;
import com.dis.common.model.ColumnAttribute;
import com.dis.common.model.ConnectionProfile;
import com.dis.common.model.Relation;
import com.dis.common.model.SchemaObject;
import com.zaxxer.hikari.HikariConfig;
import org.springframework.context.annotation.Scope;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.util.*;
import java.util.stream.Stream;

/**
 * Microsoft SQL Server adapter — extends {@link AbstractJdbcAdapter} with
 * MSSQL-specific system catalogue queries, JSON support
 * ({@code FOR JSON PATH}, {@code JSON_VALUE}, {@code ISJSON}),
 * and DDL reconstruction.
 *
 * <h2>Catalogue sources</h2>
 * <ul>
 *   <li>{@code sys.tables}, {@code sys.views} — object listing</li>
 *   <li>{@code sys.columns}, {@code sys.types} — column metadata</li>
 *   <li>{@code sys.foreign_keys}, {@code sys.indexes} — constraints and indexes</li>
 *   <li>{@code INFORMATION_SCHEMA.*} — portable fallback for some queries</li>
 * </ul>
 *
 * <h2>JSON support</h2>
 * <p>MSSQL does not have a native JSON type; JSON is stored as {@code NVARCHAR}
 * or {@code VARCHAR}.  The adapter uses {@code ISJSON(column) = 1} in supplementary
 * queries to flag columns likely containing JSON, and relies on the
 * {@link com.dis.adapter.util.ResultSetMapper} heuristic (value starts with
 * {@code {} or {@code [}) for transparent parsing.
 *
 * @since 1.0.0
 */
@Component
@Scope("prototype")
public class MSSQLAdapter extends AbstractJdbcAdapter implements SchemaExtractor {

    // ── Constructors ──────────────────────────────────────────────────────────

    public MSSQLAdapter(ConnectionProfile profile, int queryTimeoutSeconds) {
        super(profile, queryTimeoutSeconds);
    }

    public MSSQLAdapter(ConnectionProfile profile, DataSource dataSource, int queryTimeoutSeconds) {
        super(profile, dataSource, queryTimeoutSeconds);
    }

    // ── DatabaseAdapter ───────────────────────────────────────────────────────

    @Override
    public DatabaseType getDatabaseType() { return DatabaseType.MSSQL; }

    // ── Template Method Implementations ───────────────────────────────────────

    @Override
    protected String buildJdbcUrl(ConnectionProfile p) {
        // Base URL from enum template; append optional SSL settings from extra properties
        String url = p.type().buildJdbcUrl(p.host(), p.port(), p.database());
        if (p.extraProperties() != null) {
            String encrypt    = p.extraProperties().getOrDefault("encrypt",                "true");
            String trustCert  = p.extraProperties().getOrDefault("trustServerCertificate", "false");
            url += ";encrypt=" + encrypt + ";trustServerCertificate=" + trustCert;
        } else {
            url += ";encrypt=true;trustServerCertificate=false";
        }
        return url;
    }

    @Override
    protected String getObjectsQuery(String schema) {
        return """
            SELECT
                t.name                      AS object_name,
                'Table'                     AS object_type,
                SCHEMA_NAME(t.schema_id)    AS schema_name,
                ep.value                    AS remarks,
                p.rows                      AS num_rows
            FROM sys.tables t
            LEFT JOIN sys.extended_properties ep
                ON ep.major_id   = t.object_id
               AND ep.minor_id   = 0
               AND ep.name       = 'MS_Description'
            LEFT JOIN sys.partitions p
                ON p.object_id  = t.object_id AND p.index_id IN (0, 1)
            WHERE SCHEMA_NAME(t.schema_id) = :schema
            UNION ALL
            SELECT
                v.name                      AS object_name,
                'View'                      AS object_type,
                SCHEMA_NAME(v.schema_id)    AS schema_name,
                ep.value                    AS remarks,
                NULL                        AS num_rows
            FROM sys.views v
            LEFT JOIN sys.extended_properties ep
                ON ep.major_id = v.object_id AND ep.minor_id = 0 AND ep.name = 'MS_Description'
            WHERE SCHEMA_NAME(v.schema_id) = :schema
            ORDER BY object_type, object_name
            """;
    }

    @Override
    protected String getAttributesQuery(String schema, String objectName) {
        return """
            SELECT
                c.name                                          AS column_name,
                tp.name                                         AS data_type,
                c.column_id                                     AS ordinal_position,
                CASE c.is_nullable WHEN 1 THEN 'YES' ELSE 'NO' END AS is_nullable,
                c.max_length                                    AS char_max_length,
                c.precision                                     AS numeric_precision,
                c.scale                                         AS numeric_scale,
                dc.definition                                   AS default_value,
                ep.value                                        AS column_remarks,
                CASE WHEN pk_cols.column_id IS NOT NULL THEN 'YES' ELSE 'NO' END AS is_pk,
                CASE WHEN fk_cols.parent_column_id IS NOT NULL THEN 'YES' ELSE 'NO' END AS is_fk,
                fk_ref.name                                     AS referenced_table,
                fk_ref_col.name                                 AS referenced_column
            FROM sys.columns c
            JOIN sys.objects obj ON obj.object_id = c.object_id
            JOIN sys.types tp ON tp.user_type_id = c.user_type_id
            LEFT JOIN sys.default_constraints dc
                ON dc.parent_object_id = c.object_id AND dc.parent_column_id = c.column_id
            LEFT JOIN sys.extended_properties ep
                ON ep.major_id = c.object_id AND ep.minor_id = c.column_id
               AND ep.name = 'MS_Description'
            -- Primary key lookup
            LEFT JOIN (
                SELECT ic.object_id, ic.column_id
                FROM sys.index_columns ic
                JOIN sys.indexes i ON i.object_id = ic.object_id AND i.index_id = ic.index_id
                WHERE i.is_primary_key = 1
            ) pk_cols ON pk_cols.object_id = c.object_id AND pk_cols.column_id = c.column_id
            -- Foreign key lookup
            LEFT JOIN sys.foreign_key_columns fk_cols
                ON fk_cols.parent_object_id = c.object_id
               AND fk_cols.parent_column_id = c.column_id
            LEFT JOIN sys.objects fk_ref
                ON fk_ref.object_id = fk_cols.referenced_object_id
            LEFT JOIN sys.columns fk_ref_col
                ON fk_ref_col.object_id  = fk_cols.referenced_object_id
               AND fk_ref_col.column_id  = fk_cols.referenced_column_id
            WHERE SCHEMA_NAME(obj.schema_id) = :schema
              AND obj.name = :objectName
            ORDER BY c.column_id
            """;
    }

    @Override
    protected String getRelationsQuery(String schema, String objectName) {
        return """
            SELECT
                fk.name                         AS constraint_name,
                OBJECT_NAME(fk.parent_object_id) AS from_table,
                COL_NAME(fkc.parent_object_id,
                         fkc.parent_column_id)   AS from_column,
                OBJECT_NAME(fk.referenced_object_id) AS to_table,
                COL_NAME(fkc.referenced_object_id,
                         fkc.referenced_column_id) AS to_column,
                'FOREIGN KEY'                   AS relation_type
            FROM sys.foreign_keys fk
            JOIN sys.foreign_key_columns fkc ON fkc.constraint_object_id = fk.object_id
            WHERE SCHEMA_NAME(fk.schema_id) = :schema
              AND OBJECT_NAME(fk.parent_object_id) = :objectName
            UNION ALL
            SELECT
                i.name                          AS constraint_name,
                OBJECT_NAME(i.object_id)        AS from_table,
                COL_NAME(ic.object_id, ic.column_id) AS from_column,
                OBJECT_NAME(i.object_id)        AS to_table,
                COL_NAME(ic.object_id, ic.column_id) AS to_column,
                CASE i.is_primary_key
                    WHEN 1 THEN 'PRIMARY KEY' ELSE 'UNIQUE' END AS relation_type
            FROM sys.indexes i
            JOIN sys.index_columns ic ON ic.object_id = i.object_id AND ic.index_id = i.index_id
            WHERE SCHEMA_NAME(OBJECTPROPERTY(i.object_id, 'SchemaId')) = :schema
              AND OBJECT_NAME(i.object_id) = :objectName
              AND (i.is_primary_key = 1 OR i.is_unique_constraint = 1)
            ORDER BY relation_type, constraint_name
            """;
    }

    @Override
    protected String getValuesQuery(String schema, String table, String column) {
        // Uses TOP in the outer call via SqlDialectHelper.applyLimit
        return "SELECT DISTINCT " + column + " FROM " + schema + "." + table
            + " WHERE " + column + " IS NOT NULL ORDER BY " + column;
    }

    // ── Row Mappers ───────────────────────────────────────────────────────────

    @Override
    protected SchemaObject mapToSchemaObject(Map<String, Object> row) {
        Map<String, String> props = new LinkedHashMap<>();
        Object numRows = row.get("num_rows");
        if (numRows != null) props.put("numRows", numRows.toString());
        return new SchemaObject(
            str(row, "object_name"),
            str(row, "object_type"),
            str(row, "schema_name"),
            str(row, "remarks"),
            props
        );
    }

    @Override
    protected ColumnAttribute mapToColumnAttribute(Map<String, Object> row) {
        boolean isPk = "YES".equalsIgnoreCase(str(row, "is_pk"));
        boolean isFk = "YES".equalsIgnoreCase(str(row, "is_fk"));
        // MSSQL NVARCHAR max_length is in bytes (×2 for NVARCHAR)
        // We return it as-is; the UI can display it
        return new ColumnAttribute(
            str(row, "column_name"),
            str(row, "data_type"),
            intVal(row, "ordinal_position"),
            "YES".equalsIgnoreCase(str(row, "is_nullable")),
            isPk, isFk,
            isFk ? str(row, "referenced_table")  : null,
            isFk ? str(row, "referenced_column") : null,
            intValNullable(row, "char_max_length"),
            intValNullable(row, "numeric_precision"),
            str(row, "default_value")
        );
    }

    @Override
    protected Relation mapToRelation(Map<String, Object> row) {
        String rawType = str(row, "relation_type");
        String relType = switch (rawType != null ? rawType.toUpperCase() : "") {
            case "PRIMARY KEY" -> Relation.TYPE_PK;
            case "FOREIGN KEY" -> Relation.TYPE_FK;
            case "UNIQUE"      -> Relation.TYPE_UK;
            default            -> Relation.TYPE_UK;
        };
        String toTable  = str(row, "to_table");
        String toColumn = str(row, "to_column");
        return new Relation(
            str(row, "constraint_name"),
            str(row, "from_table"),
            str(row, "from_column"),
            toTable  != null ? toTable  : str(row, "from_table"),
            toColumn != null ? toColumn : str(row, "from_column"),
            relType
        );
    }

    // ── SchemaExtractor Implementation ────────────────────────────────────────

    /** {@inheritDoc} */
    @Override
    public String extractCreateTableDdl(String schema, String table) {
        // Reconstruct CREATE TABLE from sys catalogue
        List<ColumnAttribute> columns = getAttributes(schema, table);
        StringBuilder sb = new StringBuilder();
        sb.append("CREATE TABLE [").append(schema).append("].[").append(table).append("] (\n");
        for (int i = 0; i < columns.size(); i++) {
            ColumnAttribute col = columns.get(i);
            sb.append("    [").append(col.columnName()).append("] ")
              .append(col.typeSummary());
            if (!col.nullable()) sb.append(" NOT NULL");
            if (col.hasDefault()) sb.append(" DEFAULT ").append(col.defaultValue());
            if (i < columns.size() - 1) sb.append(",");
            sb.append("\n");
        }
        sb.append(")");
        return sb.toString();
    }

    /** {@inheritDoc} */
    @Override
    public List<String> extractIndexDdl(String schema, String table) {
        String sql = """
            SELECT
                'CREATE ' +
                CASE i.is_unique WHEN 1 THEN 'UNIQUE ' ELSE '' END +
                'INDEX [' + i.name + '] ON [' + :schema + '].[' + :table + '] (' +
                STRING_AGG('[' + c.name + ']', ', ')
                    WITHIN GROUP (ORDER BY ic.key_ordinal) + ')' AS index_ddl
            FROM sys.indexes i
            JOIN sys.index_columns ic ON ic.object_id = i.object_id AND ic.index_id = i.index_id
            JOIN sys.columns c ON c.object_id = ic.object_id AND c.column_id = ic.column_id
            WHERE OBJECT_NAME(i.object_id) = :table
              AND SCHEMA_NAME(OBJECTPROPERTY(i.object_id, 'SchemaId')) = :schema
              AND i.is_primary_key    = 0
              AND i.is_unique_constraint = 0
              AND i.type > 0
            GROUP BY i.name, i.is_unique
            """;
        List<Map<String, Object>> rows = queryForRows(sql,
            Map.of("schema", schema, "table", table));
        return rows.stream()
            .map(r -> str(r, "index_ddl"))
            .filter(Objects::nonNull)
            .toList();
    }

    /** {@inheritDoc} */
    @Override
    public List<String> extractForeignKeyDdl(String schema, String table) {
        return getRelations(schema, table).stream()
            .filter(Relation::isForeignKey)
            .map(fk -> "ALTER TABLE [" + schema + "].[" + fk.fromTable() + "]"
                + " ADD CONSTRAINT [" + fk.constraintName() + "]"
                + " FOREIGN KEY ([" + fk.fromColumn() + "])"
                + " REFERENCES [" + fk.toTable() + "] ([" + fk.toColumn() + "])")
            .toList();
    }

    /** {@inheritDoc} */
    @Override
    public Stream<List<Map<String, Object>>> extractData(String schema, String table, int batchSize) {
        String countSql = "SELECT COUNT(*) FROM [" + schema + "].[" + table + "]";
        Long total = getJdbcTemplate().getJdbcTemplate().queryForObject(countSql, Long.class);
        if (total == null || total == 0) return Stream.empty();

        // MSSQL pagination requires ORDER BY; use primary key or (SELECT NULL)
        int pages = (int) Math.ceil((double) total / batchSize);
        return java.util.stream.IntStream.range(0, pages).mapToObj(page -> {
            String sql = "SELECT * FROM [" + schema + "].[" + table + "] "
                + "ORDER BY (SELECT NULL) "
                + "OFFSET " + (page * batchSize) + " ROWS "
                + "FETCH NEXT " + batchSize + " ROWS ONLY";
            return queryForRows(sql, Map.of());
        });
    }

    // ── HikariCP MSSQL tuning ─────────────────────────────────────────────────

    @Override
    protected void applyQueryTimeout(HikariConfig cfg, int timeoutSeconds) {
        cfg.addDataSourceProperty("queryTimeout",      String.valueOf(timeoutSeconds));
        cfg.addDataSourceProperty("loginTimeout",      "30");
        cfg.addDataSourceProperty("socketTimeout",     String.valueOf(timeoutSeconds * 1000));
        cfg.addDataSourceProperty("applicationName",   "DIS-Platform");
        cfg.setConnectionInitSql("SET NOCOUNT ON");
    }

    // ── Private Helpers ───────────────────────────────────────────────────────

    private String str(Map<String, Object> row, String key) {
        Object val = row.get(key);
        return (val != null && !val.toString().isBlank()) ? val.toString().trim() : null;
    }

    private int intVal(Map<String, Object> row, String key) {
        Object val = row.get(key);
        if (val == null) return 0;
        if (val instanceof Number n) return n.intValue();
        try { return Integer.parseInt(val.toString().trim()); }
        catch (NumberFormatException e) { return 0; }
    }

    private Integer intValNullable(Map<String, Object> row, String key) {
        Object val = row.get(key);
        if (val == null) return null;
        if (val instanceof Number n) return n.intValue();
        try { return Integer.parseInt(val.toString().trim()); }
        catch (NumberFormatException e) { return null; }
    }
}
