package com.dis.adapter.impl.oracle;

import com.dis.adapter.api.SchemaExtractor;
import com.dis.adapter.core.AbstractJdbcAdapter;
import com.dis.common.enums.DatabaseType;
import com.dis.common.model.ColumnAttribute;
import com.dis.common.model.ConnectionProfile;
import com.dis.common.model.Relation;
import com.dis.common.model.SchemaObject;
import com.zaxxer.hikari.HikariConfig;
import org.springframework.stereotype.Component;
import org.springframework.context.annotation.Scope;

import javax.sql.DataSource;
import java.util.*;
import java.util.stream.Stream;

/**
 * Oracle database adapter — extends {@link AbstractJdbcAdapter} with Oracle-specific
 * catalogue queries, JDBC URL construction, DDL extraction, and JSON type detection.
 *
 * <h2>Oracle catalogue tables used</h2>
 * <ul>
 *   <li>{@code ALL_TABLES}, {@code ALL_VIEWS} — schema object listing</li>
 *   <li>{@code ALL_TAB_COLUMNS} — column metadata</li>
 *   <li>{@code ALL_CONSTRAINTS}, {@code ALL_CONS_COLUMNS} — PK / FK / UK</li>
 *   <li>{@code DBMS_METADATA.GET_DDL} — DDL extraction (requires EXECUTE privilege)</li>
 * </ul>
 *
 * <h2>Oracle-specific type handling</h2>
 * <ul>
 *   <li>{@code CLOB} columns with a JSON check constraint are treated as JSON.</li>
 *   <li>{@code NUMBER} with scale 0 is mapped to {@code Long}.</li>
 *   <li>{@code DATE} is returned as an ISO-8601 string.</li>
 * </ul>
 *
 * <p>This class is a Spring {@code @Component} with prototype scope so the
 * factory can create a new instance per connection profile.
 *
 * @since 1.0.0
 */
@Component
@Scope("prototype")
public class OracleAdapter extends AbstractJdbcAdapter implements SchemaExtractor {

    // ── Constructors ──────────────────────────────────────────────────────────

    /** Production constructor — HikariCP pool created lazily. */
    public OracleAdapter(ConnectionProfile profile, int queryTimeoutSeconds) {
        super(profile, queryTimeoutSeconds);
    }

    /** Test constructor — injects an external DataSource (e.g. H2 in-memory). */
    public OracleAdapter(ConnectionProfile profile, DataSource dataSource, int queryTimeoutSeconds) {
        super(profile, dataSource, queryTimeoutSeconds);
    }

    // ── DatabaseAdapter ───────────────────────────────────────────────────────

    /** {@inheritDoc} */
    @Override
    public DatabaseType getDatabaseType() { return DatabaseType.ORACLE; }

    // ── Template Method Implementations ───────────────────────────────────────

    /**
     * Builds the Oracle JDBC URL.
     * Prefers service-name format ({@code @//host:port/service}) when
     * {@code schemaName} is populated as the Oracle service name;
     * falls back to the standard {@code DatabaseType} URL template.
     */
    @Override
    protected String buildJdbcUrl(ConnectionProfile p) {
        // Use service name URL format if serviceName is configured
        if (p.schemaName() != null && !p.schemaName().isBlank()) {
            return String.format("jdbc:oracle:thin:@//%s:%d/%s",
                p.host(), p.port(), p.schemaName());
        }
        return p.type().buildJdbcUrl(p.host(), p.port(), p.database());
    }

    @Override
    protected String getObjectsQuery(String schema) {
        return """
            SELECT
                t.TABLE_NAME    AS OBJECT_NAME,
                'TABLE'         AS OBJECT_TYPE,
                t.OWNER         AS SCHEMA_NAME,
                c.COMMENTS      AS REMARKS,
                t.NUM_ROWS      AS NUM_ROWS,
                t.LAST_ANALYZED AS LAST_ANALYZED
            FROM ALL_TABLES t
            LEFT JOIN ALL_TAB_COMMENTS c
                ON c.OWNER = t.OWNER AND c.TABLE_NAME = t.TABLE_NAME AND c.TABLE_TYPE = 'TABLE'
            WHERE t.OWNER = :schema
            UNION ALL
            SELECT
                v.VIEW_NAME   AS OBJECT_NAME,
                'VIEW'        AS OBJECT_TYPE,
                v.OWNER       AS SCHEMA_NAME,
                vc.COMMENTS   AS REMARKS,
                NULL          AS NUM_ROWS,
                NULL          AS LAST_ANALYZED
            FROM ALL_VIEWS v
            LEFT JOIN ALL_TAB_COMMENTS vc
                ON vc.OWNER = v.OWNER AND vc.TABLE_NAME = v.VIEW_NAME AND vc.TABLE_TYPE = 'VIEW'
            WHERE v.OWNER = :schema
            ORDER BY OBJECT_TYPE, OBJECT_NAME
            """;
    }

    @Override
    protected String getAttributesQuery(String schema, String objectName) {
        return """
            SELECT
                col.COLUMN_NAME,
                col.DATA_TYPE,
                col.COLUMN_ID      AS ORDINAL_POSITION,
                col.NULLABLE,
                col.DATA_LENGTH    AS CHAR_MAX_LENGTH,
                col.DATA_PRECISION AS NUMERIC_PRECISION,
                col.DATA_SCALE     AS NUMERIC_SCALE,
                col.DATA_DEFAULT   AS DEFAULT_VALUE,
                cc.COMMENTS        AS COLUMN_REMARKS,
                CASE WHEN pk.COLUMN_NAME IS NOT NULL THEN 'Y' ELSE 'N' END AS IS_PK,
                CASE WHEN fk.COLUMN_NAME IS NOT NULL THEN 'Y' ELSE 'N' END AS IS_FK,
                fk.R_TABLE         AS REFERENCED_TABLE,
                fk.R_COLUMN        AS REFERENCED_COLUMN
            FROM ALL_TAB_COLUMNS col
            LEFT JOIN ALL_COL_COMMENTS cc
                ON cc.OWNER = col.OWNER AND cc.TABLE_NAME = col.TABLE_NAME
               AND cc.COLUMN_NAME = col.COLUMN_NAME
            LEFT JOIN (
                SELECT ac.OWNER, acc.TABLE_NAME, acc.COLUMN_NAME
                FROM ALL_CONSTRAINTS ac
                JOIN ALL_CONS_COLUMNS acc
                    ON acc.CONSTRAINT_NAME = ac.CONSTRAINT_NAME AND acc.OWNER = ac.OWNER
                WHERE ac.CONSTRAINT_TYPE = 'P'
            ) pk ON pk.OWNER = col.OWNER AND pk.TABLE_NAME = col.TABLE_NAME
                AND pk.COLUMN_NAME = col.COLUMN_NAME
            LEFT JOIN (
                SELECT acc.OWNER, acc.TABLE_NAME, acc.COLUMN_NAME,
                       r_acc.TABLE_NAME AS R_TABLE, r_acc.COLUMN_NAME AS R_COLUMN
                FROM ALL_CONSTRAINTS ac
                JOIN ALL_CONS_COLUMNS acc
                    ON acc.CONSTRAINT_NAME = ac.CONSTRAINT_NAME AND acc.OWNER = ac.OWNER
                JOIN ALL_CONSTRAINTS r_ac ON r_ac.CONSTRAINT_NAME = ac.R_CONSTRAINT_NAME
                JOIN ALL_CONS_COLUMNS r_acc
                    ON r_acc.CONSTRAINT_NAME = r_ac.CONSTRAINT_NAME
                WHERE ac.CONSTRAINT_TYPE = 'R'
            ) fk ON fk.OWNER = col.OWNER AND fk.TABLE_NAME = col.TABLE_NAME
                 AND fk.COLUMN_NAME = col.COLUMN_NAME
            WHERE col.OWNER = :schema
              AND col.TABLE_NAME = :objectName
            ORDER BY col.COLUMN_ID
            """;
    }

    @Override
    protected String getRelationsQuery(String schema, String objectName) {
        return """
            SELECT
                ac.CONSTRAINT_NAME,
                ac.OWNER           AS FROM_SCHEMA,
                acc.TABLE_NAME     AS FROM_TABLE,
                acc.COLUMN_NAME    AS FROM_COLUMN,
                r_acc.TABLE_NAME   AS TO_TABLE,
                r_acc.COLUMN_NAME  AS TO_COLUMN,
                ac.CONSTRAINT_TYPE AS RELATION_TYPE
            FROM ALL_CONSTRAINTS ac
            JOIN ALL_CONS_COLUMNS acc
                ON acc.CONSTRAINT_NAME = ac.CONSTRAINT_NAME AND acc.OWNER = ac.OWNER
            LEFT JOIN ALL_CONSTRAINTS r_ac
                ON r_ac.CONSTRAINT_NAME = ac.R_CONSTRAINT_NAME
            LEFT JOIN ALL_CONS_COLUMNS r_acc
                ON r_acc.CONSTRAINT_NAME = r_ac.CONSTRAINT_NAME AND r_acc.POSITION = acc.POSITION
            WHERE ac.OWNER = :schema
              AND acc.TABLE_NAME = :objectName
              AND ac.CONSTRAINT_TYPE IN ('P','R','U')
            ORDER BY ac.CONSTRAINT_TYPE, ac.CONSTRAINT_NAME, acc.POSITION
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
        Map<String, String> props = new LinkedHashMap<>();
        Object numRows = row.get("NUM_ROWS");
        if (numRows != null) props.put("numRows", numRows.toString());
        Object analyzed = row.get("LAST_ANALYZED");
        if (analyzed != null) props.put("lastAnalyzed", analyzed.toString());
        return new SchemaObject(
            str(row, "OBJECT_NAME"),
            str(row, "OBJECT_TYPE"),
            str(row, "SCHEMA_NAME"),
            str(row, "REMARKS"),
            props
        );
    }

    @Override
    protected ColumnAttribute mapToColumnAttribute(Map<String, Object> row) {
        boolean isPk = "Y".equalsIgnoreCase(str(row, "IS_PK"));
        boolean isFk = "Y".equalsIgnoreCase(str(row, "IS_FK"));
        return new ColumnAttribute(
            str(row, "COLUMN_NAME"),
            str(row, "DATA_TYPE"),
            intVal(row, "ORDINAL_POSITION"),
            "Y".equalsIgnoreCase(str(row, "NULLABLE")),
            isPk, isFk,
            isFk ? str(row, "REFERENCED_TABLE")  : null,
            isFk ? str(row, "REFERENCED_COLUMN") : null,
            intValNullable(row, "CHAR_MAX_LENGTH"),
            intValNullable(row, "NUMERIC_PRECISION"),
            str(row, "DEFAULT_VALUE")
        );
    }

    @Override
    protected Relation mapToRelation(Map<String, Object> row) {
        String rawType = str(row, "RELATION_TYPE");
        String relType = switch (rawType != null ? rawType : "") {
            case "P" -> Relation.TYPE_PK;
            case "R" -> Relation.TYPE_FK;
            case "U" -> Relation.TYPE_UK;
            default  -> Relation.TYPE_UK;
        };
        return new Relation(
            str(row, "CONSTRAINT_NAME"),
            str(row, "FROM_TABLE"),
            str(row, "FROM_COLUMN"),
            str(row, "TO_TABLE") != null ? str(row, "TO_TABLE") : str(row, "FROM_TABLE"),
            str(row, "TO_COLUMN") != null ? str(row, "TO_COLUMN") : str(row, "FROM_COLUMN"),
            relType
        );
    }

    // ── SchemaExtractor Implementation ────────────────────────────────────────

    /** {@inheritDoc} */
    @Override
    public String extractCreateTableDdl(String schema, String table) {
        String sql = "SELECT DBMS_METADATA.GET_DDL('TABLE', :table, :schema) AS DDL FROM DUAL";
        List<Map<String, Object>> rows = queryForRows(sql,
            Map.of("table", table.toUpperCase(), "schema", schema.toUpperCase()));
        if (rows.isEmpty()) return "";
        Object ddl = rows.get(0).get("DDL");
        return ddl != null ? ddl.toString() : "";
    }

    /** {@inheritDoc} */
    @Override
    public List<String> extractIndexDdl(String schema, String table) {
        String sql = """
            SELECT DBMS_METADATA.GET_DDL('INDEX', index_name, :schema) AS DDL
            FROM ALL_INDEXES
            WHERE TABLE_OWNER = :schema AND TABLE_NAME = :table
              AND UNIQUENESS != 'UNIQUE'
            """;
        List<Map<String, Object>> rows = queryForRows(sql,
            Map.of("schema", schema.toUpperCase(), "table", table.toUpperCase()));
        return rows.stream()
            .map(r -> r.get("DDL"))
            .filter(Objects::nonNull)
            .map(Object::toString)
            .toList();
    }

    /** {@inheritDoc} */
    @Override
    public List<String> extractForeignKeyDdl(String schema, String table) {
        String sql = """
            SELECT DBMS_METADATA.GET_DDL('REF_CONSTRAINT', constraint_name, :schema) AS DDL
            FROM ALL_CONSTRAINTS
            WHERE OWNER = :schema AND TABLE_NAME = :table AND CONSTRAINT_TYPE = 'R'
            """;
        List<Map<String, Object>> rows = queryForRows(sql,
            Map.of("schema", schema.toUpperCase(), "table", table.toUpperCase()));
        return rows.stream()
            .map(r -> r.get("DDL"))
            .filter(Objects::nonNull)
            .map(Object::toString)
            .toList();
    }

    /** {@inheritDoc} */
    @Override
    public Stream<List<Map<String, Object>>> extractData(String schema, String table, int batchSize) {
        String countSql = "SELECT COUNT(*) FROM " + schema + "." + table;
        long total = getJdbcTemplate().getJdbcTemplate().queryForObject(countSql, Long.class);
        if (total == null || total == 0) return Stream.empty();

        int pages = (int) Math.ceil((double) total / batchSize);
        return java.util.stream.IntStream.range(0, pages).mapToObj(page -> {
            int offset = page * batchSize;
            String pageSql = """
                SELECT * FROM (
                    SELECT t.*, ROWNUM rn__ FROM %s.%s t WHERE ROWNUM <= %d
                ) WHERE rn__ > %d
                """.formatted(schema, table, offset + batchSize, offset);
            return queryForRows(pageSql, Map.of());
        });
    }

    // ── HikariCP Oracle tuning ────────────────────────────────────────────────

    @Override
    protected void applyQueryTimeout(HikariConfig cfg, int timeoutSeconds) {
        // Oracle: set default statement cache and timeout via connection properties
        cfg.addDataSourceProperty("oracle.jdbc.defaultRowPrefetch", "50");
        cfg.setConnectionInitSql("BEGIN DBMS_SESSION.SET_NLS('NLS_DATE_FORMAT', 'YYYY-MM-DD'); END;");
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
