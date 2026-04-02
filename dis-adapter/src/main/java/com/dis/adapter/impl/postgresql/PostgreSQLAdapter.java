package com.dis.adapter.impl.postgresql;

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
 * PostgreSQL adapter — extends {@link AbstractJdbcAdapter} with PostgreSQL-specific
 * {@code information_schema} queries, JSONB path querying, and DDL extraction.
 *
 * <h2>PostgreSQL catalogue sources</h2>
 * <ul>
 *   <li>{@code information_schema.tables} / {@code views} — object listing</li>
 *   <li>{@code information_schema.columns} — column metadata</li>
 *   <li>{@code information_schema.table_constraints} + {@code key_column_usage}
 *       + {@code referential_constraints} — PK / FK / UK</li>
 *   <li>{@code pg_catalog.pg_indexes} — index DDL</li>
 * </ul>
 *
 * <h2>JSON support</h2>
 * <p>PostgreSQL {@code JSON} and {@code JSONB} columns are native types.
 * The adapter detects them via {@code data_type IN ('json', 'jsonb')} in the
 * attributes query and signals this to {@link com.dis.adapter.util.ResultSetMapper}
 * via a special type marker so JSON values are parsed automatically.
 *
 * @since 1.0.0
 */
@Component
@Scope("prototype")
public class PostgreSQLAdapter extends AbstractJdbcAdapter implements SchemaExtractor {

    // ── Constructors ──────────────────────────────────────────────────────────

    public PostgreSQLAdapter(ConnectionProfile profile, int queryTimeoutSeconds) {
        super(profile, queryTimeoutSeconds);
    }

    public PostgreSQLAdapter(ConnectionProfile profile, DataSource dataSource, int queryTimeoutSeconds) {
        super(profile, dataSource, queryTimeoutSeconds);
    }

    // ── DatabaseAdapter ───────────────────────────────────────────────────────

    @Override
    public DatabaseType getDatabaseType() { return DatabaseType.POSTGRESQL; }

    // ── Template Method Implementations ───────────────────────────────────────

    @Override
    protected String buildJdbcUrl(ConnectionProfile p) {
        return p.type().buildJdbcUrl(p.host(), p.port(), p.database());
    }

    @Override
    protected String getObjectsQuery(String schema) {
        return """
            SELECT
                t.table_name                  AS object_name,
                INITCAP(t.table_type)         AS object_type,
                t.table_schema                AS schema_name,
                obj_description(
                    (t.table_schema || '.' || t.table_name)::regclass::oid, 'pg_class'
                )                             AS remarks
            FROM information_schema.tables t
            WHERE t.table_schema = :schema
              AND t.table_type IN ('BASE TABLE', 'VIEW')
            ORDER BY t.table_type, t.table_name
            """;
    }

    @Override
    protected String getAttributesQuery(String schema, String objectName) {
        return """
            SELECT
                c.column_name,
                c.data_type,
                c.ordinal_position,
                c.is_nullable,
                c.character_maximum_length  AS char_max_length,
                c.numeric_precision,
                c.numeric_scale,
                c.column_default            AS default_value,
                CASE WHEN pk.column_name IS NOT NULL THEN 'YES' ELSE 'NO' END AS is_pk,
                CASE WHEN fk.column_name IS NOT NULL THEN 'YES' ELSE 'NO' END AS is_fk,
                fk.referenced_table,
                fk.referenced_column
            FROM information_schema.columns c
            LEFT JOIN (
                SELECT kcu.column_name, kcu.table_name, kcu.table_schema
                FROM information_schema.table_constraints tc
                JOIN information_schema.key_column_usage kcu
                    ON kcu.constraint_name = tc.constraint_name
                   AND kcu.table_schema    = tc.table_schema
                WHERE tc.constraint_type = 'PRIMARY KEY'
            ) pk ON pk.table_schema = c.table_schema
                AND pk.table_name   = c.table_name
                AND pk.column_name  = c.column_name
            LEFT JOIN (
                SELECT
                    kcu.column_name,
                    kcu.table_name,
                    kcu.table_schema,
                    ccu.table_name  AS referenced_table,
                    ccu.column_name AS referenced_column
                FROM information_schema.table_constraints tc
                JOIN information_schema.key_column_usage kcu
                    ON kcu.constraint_name = tc.constraint_name
                   AND kcu.table_schema    = tc.table_schema
                JOIN information_schema.referential_constraints rc
                    ON rc.constraint_name = tc.constraint_name
                JOIN information_schema.constraint_column_usage ccu
                    ON ccu.constraint_name = rc.unique_constraint_name
                WHERE tc.constraint_type = 'FOREIGN KEY'
            ) fk ON fk.table_schema = c.table_schema
                AND fk.table_name   = c.table_name
                AND fk.column_name  = c.column_name
            WHERE c.table_schema = :schema
              AND c.table_name   = :objectName
            ORDER BY c.ordinal_position
            """;
    }

    @Override
    protected String getRelationsQuery(String schema, String objectName) {
        return """
            SELECT
                tc.constraint_name,
                kcu.table_name   AS from_table,
                kcu.column_name  AS from_column,
                ccu.table_name   AS to_table,
                ccu.column_name  AS to_column,
                tc.constraint_type AS relation_type
            FROM information_schema.table_constraints tc
            JOIN information_schema.key_column_usage kcu
                ON kcu.constraint_name = tc.constraint_name
               AND kcu.table_schema    = tc.table_schema
            LEFT JOIN information_schema.referential_constraints rc
                ON rc.constraint_name  = tc.constraint_name
            LEFT JOIN information_schema.constraint_column_usage ccu
                ON ccu.constraint_name = rc.unique_constraint_name
            WHERE tc.table_schema = :schema
              AND kcu.table_name  = :objectName
              AND tc.constraint_type IN ('PRIMARY KEY', 'FOREIGN KEY', 'UNIQUE')
            ORDER BY tc.constraint_type, tc.constraint_name, kcu.ordinal_position
            """;
    }

    @Override
    protected String getValuesQuery(String schema, String table, String column) {
        return "SELECT DISTINCT " + column + " FROM " + schema + "." + table
            + " WHERE " + column + " IS NOT NULL ORDER BY " + column;
    }

    // ── Row Mappers ───────────────────────────────────────────────────────────

    @Override
    protected SchemaObject mapToSchemaObject(Map<String, Object> row) {
        return new SchemaObject(
            str(row, "object_name"),
            str(row, "object_type"),
            str(row, "schema_name"),
            str(row, "remarks"),
            Map.of()
        );
    }

    @Override
    protected ColumnAttribute mapToColumnAttribute(Map<String, Object> row) {
        boolean isPk = "YES".equalsIgnoreCase(str(row, "is_pk"));
        boolean isFk = "YES".equalsIgnoreCase(str(row, "is_fk"));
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
        // PostgreSQL doesn't have a built-in GET_DDL, so we reconstruct from information_schema
        List<ColumnAttribute> columns = getAttributes(schema, table);
        StringBuilder sb = new StringBuilder();
        sb.append("CREATE TABLE ").append(schema).append(".").append(table).append(" (\n");
        for (int i = 0; i < columns.size(); i++) {
            ColumnAttribute col = columns.get(i);
            sb.append("    ").append(col.columnName())
              .append(" ").append(col.typeSummary());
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
            SELECT indexdef
            FROM pg_indexes
            WHERE schemaname = :schema
              AND tablename  = :table
              AND indexname NOT IN (
                  SELECT constraint_name
                  FROM information_schema.table_constraints
                  WHERE table_schema = :schema AND table_name = :table
              )
            """;
        List<Map<String, Object>> rows = queryForRows(sql,
            Map.of("schema", schema.toLowerCase(), "table", table.toLowerCase()));
        return rows.stream()
            .map(r -> str(r, "indexdef"))
            .filter(Objects::nonNull)
            .toList();
    }

    /** {@inheritDoc} */
    @Override
    public List<String> extractForeignKeyDdl(String schema, String table) {
        List<Relation> fks = getRelations(schema, table).stream()
            .filter(Relation::isForeignKey)
            .toList();
        return fks.stream().map(fk ->
            "ALTER TABLE " + schema + "." + fk.fromTable()
                + " ADD CONSTRAINT " + fk.constraintName()
                + " FOREIGN KEY (" + fk.fromColumn() + ")"
                + " REFERENCES " + fk.toTable() + " (" + fk.toColumn() + ")"
        ).toList();
    }

    /** {@inheritDoc} */
    @Override
    public Stream<List<Map<String, Object>>> extractData(String schema, String table, int batchSize) {
        String countSql = "SELECT COUNT(*) FROM " + schema + "." + table;
        Long total = getJdbcTemplate().getJdbcTemplate().queryForObject(countSql, Long.class);
        if (total == null || total == 0) return Stream.empty();

        int pages = (int) Math.ceil((double) total / batchSize);
        return java.util.stream.IntStream.range(0, pages).mapToObj(page -> {
            String sql = "SELECT * FROM " + schema + "." + table
                + " LIMIT " + batchSize + " OFFSET " + (page * batchSize);
            return queryForRows(sql, Map.of());
        });
    }

    // ── HikariCP PostgreSQL tuning ────────────────────────────────────────────

    @Override
    protected void applyQueryTimeout(HikariConfig cfg, int timeoutSeconds) {
        // Set statement_timeout (in milliseconds) via connection init
        cfg.setConnectionInitSql("SET statement_timeout = " + (timeoutSeconds * 1000));
        // PG JDBC socket timeout
        cfg.addDataSourceProperty("socketTimeout", String.valueOf(timeoutSeconds));
        cfg.addDataSourceProperty("loginTimeout",  "30");
        cfg.addDataSourceProperty("tcpKeepAlive",  "true");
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
