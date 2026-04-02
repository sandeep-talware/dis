package com.dis.migration.engine;

import com.dis.common.enums.DatabaseType;
import com.dis.common.exception.MigrationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Translates CREATE TABLE DDL statements from one database dialect to another.
 *
 * <h2>Supported translation paths</h2>
 * <pre>
 *   Oracle     → PostgreSQL
 *   Oracle     → MSSQL
 *   PostgreSQL → Oracle
 *   PostgreSQL → MSSQL
 *   MSSQL      → Oracle
 *   MSSQL      → PostgreSQL
 * </pre>
 *
 * <h2>Type mapping tables</h2>
 * <p>Type mappings are defined as static {@link Map}s keyed by
 * {@code "SOURCE_TYPE→TARGET_TYPE"} direction strings.  Each entry maps a
 * source type pattern (regex group 1 = type name, group 2 = optional precision)
 * to a target type template.
 *
 * <h2>Lossy conversions</h2>
 * <p>Potentially lossy conversions (e.g. {@code CLOB→VARCHAR(MAX)}) are logged
 * as warnings.  The translated DDL is still produced — the caller should inspect
 * the warnings before proceeding.
 *
 * @since 1.0.0
 */
@Service
public class SchemaTranslator {

    private static final Logger log = LoggerFactory.getLogger(SchemaTranslator.class);

    // ── Type Mapping Matrices ─────────────────────────────────────────────────

    /**
     * Oracle → PostgreSQL type mappings.
     * Key: Oracle type (uppercase, no precision). Value: PostgreSQL equivalent.
     */
    private static final Map<String, String> ORACLE_TO_PG = Map.ofEntries(
        // Numeric
        Map.entry("NUMBER",          "NUMERIC"),           // NUMBER(p,s) → NUMERIC(p,s)
        Map.entry("NUMBER_INTEGER",  "BIGINT"),            // NUMBER without scale → BIGINT
        Map.entry("INTEGER",         "INTEGER"),
        Map.entry("INT",             "INTEGER"),
        Map.entry("SMALLINT",        "SMALLINT"),
        Map.entry("FLOAT",           "DOUBLE PRECISION"),
        Map.entry("BINARY_FLOAT",    "REAL"),
        Map.entry("BINARY_DOUBLE",   "DOUBLE PRECISION"),
        // String
        Map.entry("VARCHAR2",        "VARCHAR"),
        Map.entry("NVARCHAR2",       "VARCHAR"),
        Map.entry("CHAR",            "CHAR"),
        Map.entry("NCHAR",           "CHAR"),
        Map.entry("CLOB",            "TEXT"),              // Lossy: no length limit in PG TEXT
        Map.entry("NCLOB",           "TEXT"),
        Map.entry("LONG",            "TEXT"),
        // Binary
        Map.entry("BLOB",            "BYTEA"),
        Map.entry("RAW",             "BYTEA"),
        Map.entry("LONG RAW",        "BYTEA"),
        // Date/Time
        Map.entry("DATE",            "TIMESTAMP"),         // Oracle DATE has time component
        Map.entry("TIMESTAMP",       "TIMESTAMP"),
        Map.entry("TIMESTAMP WITH TIME ZONE",    "TIMESTAMP WITH TIME ZONE"),
        Map.entry("TIMESTAMP WITH LOCAL TIME ZONE", "TIMESTAMP WITH TIME ZONE"),
        Map.entry("INTERVAL YEAR TO MONTH",      "INTERVAL"),
        Map.entry("INTERVAL DAY TO SECOND",      "INTERVAL"),
        // Other
        Map.entry("XMLTYPE",         "XML"),
        Map.entry("ROWID",           "VARCHAR(18)"),
        Map.entry("BOOLEAN",         "BOOLEAN"),
        Map.entry("SDO_GEOMETRY",    "geometry")           // Requires PostGIS
    );

    /**
     * Oracle → MSSQL type mappings.
     */
    private static final Map<String, String> ORACLE_TO_MSSQL = Map.ofEntries(
        Map.entry("NUMBER",          "DECIMAL"),
        Map.entry("NUMBER_INTEGER",  "BIGINT"),
        Map.entry("INTEGER",         "INT"),
        Map.entry("INT",             "INT"),
        Map.entry("SMALLINT",        "SMALLINT"),
        Map.entry("FLOAT",           "FLOAT"),
        Map.entry("BINARY_FLOAT",    "REAL"),
        Map.entry("BINARY_DOUBLE",   "FLOAT(53)"),
        Map.entry("VARCHAR2",        "NVARCHAR"),
        Map.entry("NVARCHAR2",       "NVARCHAR"),
        Map.entry("CHAR",            "NCHAR"),
        Map.entry("NCHAR",           "NCHAR"),
        Map.entry("CLOB",            "NVARCHAR(MAX)"),
        Map.entry("NCLOB",           "NVARCHAR(MAX)"),
        Map.entry("LONG",            "NVARCHAR(MAX)"),
        Map.entry("BLOB",            "VARBINARY(MAX)"),
        Map.entry("RAW",             "VARBINARY"),
        Map.entry("DATE",            "DATETIME2"),
        Map.entry("TIMESTAMP",       "DATETIME2"),
        Map.entry("TIMESTAMP WITH TIME ZONE",    "DATETIMEOFFSET"),
        Map.entry("TIMESTAMP WITH LOCAL TIME ZONE", "DATETIMEOFFSET"),
        Map.entry("XMLTYPE",         "XML"),
        Map.entry("BOOLEAN",         "BIT"),
        Map.entry("ROWID",           "NVARCHAR(18)")
    );

    /**
     * PostgreSQL → Oracle type mappings.
     */
    private static final Map<String, String> PG_TO_ORACLE = Map.ofEntries(
        Map.entry("INTEGER",         "NUMBER(10)"),
        Map.entry("INT",             "NUMBER(10)"),
        Map.entry("INT4",            "NUMBER(10)"),
        Map.entry("BIGINT",          "NUMBER(19)"),
        Map.entry("INT8",            "NUMBER(19)"),
        Map.entry("SMALLINT",        "NUMBER(5)"),
        Map.entry("INT2",            "NUMBER(5)"),
        Map.entry("NUMERIC",         "NUMBER"),
        Map.entry("DECIMAL",         "NUMBER"),
        Map.entry("REAL",            "BINARY_FLOAT"),
        Map.entry("FLOAT",           "BINARY_DOUBLE"),
        Map.entry("DOUBLE PRECISION","BINARY_DOUBLE"),
        Map.entry("FLOAT4",          "BINARY_FLOAT"),
        Map.entry("FLOAT8",          "BINARY_DOUBLE"),
        Map.entry("BOOLEAN",         "NUMBER(1)"),          // Oracle has no BOOLEAN in DDL
        Map.entry("BOOL",            "NUMBER(1)"),
        Map.entry("VARCHAR",         "VARCHAR2"),
        Map.entry("CHARACTER VARYING","VARCHAR2"),
        Map.entry("CHAR",            "CHAR"),
        Map.entry("CHARACTER",       "CHAR"),
        Map.entry("TEXT",            "CLOB"),
        Map.entry("BYTEA",           "BLOB"),
        Map.entry("DATE",            "DATE"),
        Map.entry("TIMESTAMP",       "TIMESTAMP"),
        Map.entry("TIMESTAMP WITHOUT TIME ZONE", "TIMESTAMP"),
        Map.entry("TIMESTAMP WITH TIME ZONE",    "TIMESTAMP WITH TIME ZONE"),
        Map.entry("TIME",            "DATE"),
        Map.entry("INTERVAL",        "INTERVAL DAY TO SECOND"),
        Map.entry("UUID",            "VARCHAR2(36)"),
        Map.entry("JSON",            "CLOB CHECK (IS JSON)"),
        Map.entry("JSONB",           "CLOB CHECK (IS JSON)"),
        Map.entry("XML",             "XMLTYPE"),
        Map.entry("SERIAL",          "NUMBER"),
        Map.entry("BIGSERIAL",       "NUMBER")
    );

    /**
     * PostgreSQL → MSSQL type mappings.
     */
    private static final Map<String, String> PG_TO_MSSQL = Map.ofEntries(
        Map.entry("INTEGER",         "INT"),
        Map.entry("INT",             "INT"),
        Map.entry("INT4",            "INT"),
        Map.entry("BIGINT",          "BIGINT"),
        Map.entry("INT8",            "BIGINT"),
        Map.entry("SMALLINT",        "SMALLINT"),
        Map.entry("INT2",            "SMALLINT"),
        Map.entry("NUMERIC",         "DECIMAL"),
        Map.entry("DECIMAL",         "DECIMAL"),
        Map.entry("REAL",            "REAL"),
        Map.entry("FLOAT",           "FLOAT"),
        Map.entry("DOUBLE PRECISION","FLOAT(53)"),
        Map.entry("BOOLEAN",         "BIT"),
        Map.entry("BOOL",            "BIT"),
        Map.entry("VARCHAR",         "NVARCHAR"),
        Map.entry("CHARACTER VARYING","NVARCHAR"),
        Map.entry("CHAR",            "NCHAR"),
        Map.entry("TEXT",            "NVARCHAR(MAX)"),
        Map.entry("BYTEA",           "VARBINARY(MAX)"),
        Map.entry("DATE",            "DATE"),
        Map.entry("TIMESTAMP",       "DATETIME2"),
        Map.entry("TIMESTAMP WITHOUT TIME ZONE","DATETIME2"),
        Map.entry("TIMESTAMP WITH TIME ZONE",   "DATETIMEOFFSET"),
        Map.entry("TIME",            "TIME"),
        Map.entry("INTERVAL",        "VARCHAR(30)"),
        Map.entry("UUID",            "UNIQUEIDENTIFIER"),
        Map.entry("JSON",            "NVARCHAR(MAX)"),
        Map.entry("JSONB",           "NVARCHAR(MAX)"),
        Map.entry("XML",             "XML"),
        Map.entry("SERIAL",          "INT IDENTITY(1,1)"),
        Map.entry("BIGSERIAL",       "BIGINT IDENTITY(1,1)")
    );

    /**
     * MSSQL → PostgreSQL type mappings.
     */
    private static final Map<String, String> MSSQL_TO_PG = Map.ofEntries(
        Map.entry("INT",             "INTEGER"),
        Map.entry("BIGINT",          "BIGINT"),
        Map.entry("SMALLINT",        "SMALLINT"),
        Map.entry("TINYINT",         "SMALLINT"),
        Map.entry("DECIMAL",         "NUMERIC"),
        Map.entry("NUMERIC",         "NUMERIC"),
        Map.entry("FLOAT",           "DOUBLE PRECISION"),
        Map.entry("REAL",            "REAL"),
        Map.entry("MONEY",           "NUMERIC(19,4)"),
        Map.entry("SMALLMONEY",      "NUMERIC(10,4)"),
        Map.entry("BIT",             "BOOLEAN"),
        Map.entry("CHAR",            "CHAR"),
        Map.entry("VARCHAR",         "VARCHAR"),
        Map.entry("NCHAR",           "CHAR"),
        Map.entry("NVARCHAR",        "VARCHAR"),
        Map.entry("TEXT",            "TEXT"),
        Map.entry("NTEXT",           "TEXT"),
        Map.entry("BINARY",          "BYTEA"),
        Map.entry("VARBINARY",       "BYTEA"),
        Map.entry("IMAGE",           "BYTEA"),
        Map.entry("DATE",            "DATE"),
        Map.entry("TIME",            "TIME"),
        Map.entry("DATETIME",        "TIMESTAMP"),
        Map.entry("DATETIME2",       "TIMESTAMP"),
        Map.entry("SMALLDATETIME",   "TIMESTAMP"),
        Map.entry("DATETIMEOFFSET",  "TIMESTAMP WITH TIME ZONE"),
        Map.entry("UNIQUEIDENTIFIER","UUID"),
        Map.entry("XML",             "XML"),
        Map.entry("ROWVERSION",      "BYTEA"),
        Map.entry("TIMESTAMP",       "BYTEA"),    // MSSQL TIMESTAMP ≠ datetime
        Map.entry("GEOMETRY",        "geometry"),
        Map.entry("GEOGRAPHY",       "geography")
    );

    /**
     * MSSQL → Oracle type mappings.
     */
    private static final Map<String, String> MSSQL_TO_ORACLE = Map.ofEntries(
        Map.entry("INT",             "NUMBER(10)"),
        Map.entry("BIGINT",          "NUMBER(19)"),
        Map.entry("SMALLINT",        "NUMBER(5)"),
        Map.entry("TINYINT",         "NUMBER(3)"),
        Map.entry("DECIMAL",         "NUMBER"),
        Map.entry("NUMERIC",         "NUMBER"),
        Map.entry("FLOAT",           "BINARY_DOUBLE"),
        Map.entry("REAL",            "BINARY_FLOAT"),
        Map.entry("MONEY",           "NUMBER(19,4)"),
        Map.entry("SMALLMONEY",      "NUMBER(10,4)"),
        Map.entry("BIT",             "NUMBER(1)"),
        Map.entry("CHAR",            "CHAR"),
        Map.entry("VARCHAR",         "VARCHAR2"),
        Map.entry("NCHAR",           "NCHAR"),
        Map.entry("NVARCHAR",        "NVARCHAR2"),
        Map.entry("TEXT",            "CLOB"),
        Map.entry("NTEXT",           "NCLOB"),
        Map.entry("BINARY",          "RAW"),
        Map.entry("VARBINARY",       "RAW"),
        Map.entry("IMAGE",           "BLOB"),
        Map.entry("DATE",            "DATE"),
        Map.entry("TIME",            "TIMESTAMP"),
        Map.entry("DATETIME",        "TIMESTAMP"),
        Map.entry("DATETIME2",       "TIMESTAMP"),
        Map.entry("SMALLDATETIME",   "DATE"),
        Map.entry("DATETIMEOFFSET",  "TIMESTAMP WITH TIME ZONE"),
        Map.entry("UNIQUEIDENTIFIER","VARCHAR2(36)"),
        Map.entry("XML",             "XMLTYPE"),
        Map.entry("ROWVERSION",      "RAW(8)")
    );

    // ── Direction Registry ────────────────────────────────────────────────────

    private static final Map<String, Map<String, String>> TYPE_MAPS;
    static {
        Map<String, Map<String, String>> m = new HashMap<>();
        m.put(key(DatabaseType.ORACLE,     DatabaseType.POSTGRESQL), ORACLE_TO_PG);
        m.put(key(DatabaseType.ORACLE,     DatabaseType.MSSQL),      ORACLE_TO_MSSQL);
        m.put(key(DatabaseType.POSTGRESQL, DatabaseType.ORACLE),     PG_TO_ORACLE);
        m.put(key(DatabaseType.POSTGRESQL, DatabaseType.MSSQL),      PG_TO_MSSQL);
        m.put(key(DatabaseType.MSSQL,      DatabaseType.POSTGRESQL), MSSQL_TO_PG);
        m.put(key(DatabaseType.MSSQL,      DatabaseType.ORACLE),     MSSQL_TO_ORACLE);
        TYPE_MAPS = Collections.unmodifiableMap(m);
    }

    // ── Patterns ─────────────────────────────────────────────────────────────

    /**
     * Matches a column definition: {@code column_name  DATA_TYPE[(precision,scale)]  [NULL/NOT NULL] [DEFAULT...]}
     * Groups: (1) column name, (2) data type name, (3) optional precision/scale, (4) rest of constraints
     */
    private static final Pattern COLUMN_DEF = Pattern.compile(
        "(?i)^\\s*(\\w+)\\s+([A-Z][A-Z0-9 ]*?)(?:\\s*\\(([^)]+)\\))?(\\s+.+)?$"
    );

    // ── Public API ────────────────────────────────────────────────────────────

    /**
     * Translates a {@code CREATE TABLE} DDL statement from the source dialect
     * to the target dialect.
     *
     * <p>The translator processes the DDL line-by-line:
     * <ul>
     *   <li>The {@code CREATE TABLE} header is adapted for the target dialect.</li>
     *   <li>Each column definition has its type replaced using the appropriate
     *       type mapping table.</li>
     *   <li>Constraint clauses (PRIMARY KEY, NOT NULL) are preserved.</li>
     *   <li>Database-specific directives (Oracle {@code TABLESPACE}, MSSQL {@code ON [PRIMARY]})
     *       are stripped from the output.</li>
     * </ul>
     *
     * @param sourceDdl  the CREATE TABLE DDL in the source dialect
     * @param from       source database type
     * @param to         target database type
     * @return translated DDL string for the target database
     * @throws MigrationException if the translation path is unsupported
     */
    public String translateCreateTable(String sourceDdl, DatabaseType from, DatabaseType to) {
        if (from == to) return sourceDdl; // same dialect — no translation needed

        Map<String, String> typeMap = getTypeMap(from, to);
        List<String> warnings = new ArrayList<>();
        StringBuilder result  = new StringBuilder();

        String[] lines = sourceDdl.split("\n");
        for (String line : lines) {
            String translated = translateLine(line.trim(), typeMap, from, to, warnings);
            result.append(translated).append("\n");
        }

        if (!warnings.isEmpty()) {
            log.warn("DDL translation {} → {} produced {} warning(s): {}",
                from, to, warnings.size(), warnings);
        }

        return result.toString().trim();
    }

    /**
     * Maps a single source type name to the target type.
     *
     * <p>Returns the mapped type or the original type (unchanged) if no mapping
     * is found — this preserves unknown/custom types and logs a warning.
     *
     * @param sourceType source type string (e.g. {@code "VARCHAR2"})
     * @param precision  optional precision/scale string (e.g. {@code "200"} or {@code "10,2"})
     * @param from       source database type
     * @param to         target database type
     * @return target type string
     */
    public String mapType(String sourceType, String precision, DatabaseType from, DatabaseType to) {
        if (from == to) {
            return precision != null ? sourceType + "(" + precision + ")" : sourceType;
        }
        Map<String, String> typeMap = getTypeMap(from, to);
        String upper = sourceType.trim().toUpperCase();

        // Check for integer-form NUMBER (Oracle NUMBER without scale = integer)
        if ("NUMBER".equals(upper) && precision != null && !precision.contains(",")) {
            String intTarget = typeMap.get("NUMBER_INTEGER");
            if (intTarget != null) return intTarget;
        }

        String target = typeMap.get(upper);
        if (target == null) {
            log.warn("No type mapping for '{}' ({} → {}) — using as-is", sourceType, from, to);
            return precision != null ? sourceType + "(" + precision + ")" : sourceType;
        }

        // Carry precision through if target type supports it and doesn't already have it
        if (precision != null && !target.contains("(") && typeAcceptsPrecision(target)) {
            return target + "(" + precision + ")";
        }
        return target;
    }

    /**
     * Returns all type conflicts between two database types for a given list of
     * column definitions.
     *
     * @param columnDefs list of {@code "columnName:sourceType"} strings
     * @param from       source database type
     * @param to         target database type
     * @return map of {@code "columnName:sourceType"} → conflict description; empty if none
     */
    public Map<String, String> detectConflicts(
        List<String> columnDefs,
        DatabaseType from,
        DatabaseType to
    ) {
        if (from == to) return Collections.emptyMap();
        Map<String, String> conflicts = new LinkedHashMap<>();
        Map<String, String> typeMap   = getTypeMap(from, to);

        for (String def : columnDefs) {
            String[] parts  = def.split(":");
            String colName  = parts.length > 0 ? parts[0] : def;
            String srcType  = parts.length > 1 ? parts[1].toUpperCase() : "";
            String tgtType  = typeMap.get(srcType);

            if (tgtType == null) {
                conflicts.put(colName + ":" + srcType, "No mapping found — will use source type");
            } else if (isLossyConversion(srcType, tgtType, from, to)) {
                conflicts.put(colName + ":" + srcType, "Lossy: " + srcType + " → " + tgtType);
            }
        }
        return conflicts;
    }

    // ── Private Helpers ───────────────────────────────────────────────────────

    private String translateLine(String line, Map<String, String> typeMap,
        DatabaseType from, DatabaseType to, List<String> warnings
    ) {
        if (line.isEmpty()) return line;

        // Keep CREATE TABLE header — adapt quoting style
        String upper = line.toUpperCase();
        if (upper.startsWith("CREATE TABLE")) {
            return adaptCreateTableHeader(line, to);
        }
        // Strip source-specific storage clauses
        if (upper.startsWith("TABLESPACE") || upper.startsWith("ON [PRIMARY]")
            || upper.startsWith("STORAGE") || upper.startsWith("SEGMENT CREATION")) {
            return ""; // drop this line
        }
        // Primary key / constraint lines — keep as-is (standard SQL)
        if (upper.contains("PRIMARY KEY") || upper.contains("CONSTRAINT")
            || upper.contains("UNIQUE") || upper.startsWith(")")) {
            return line;
        }

        // Column definition line — translate the type
        Matcher m = COLUMN_DEF.matcher(line);
        if (m.matches()) {
            String colName   = m.group(1);
            String srcType   = m.group(2).trim().toUpperCase();
            String precision = m.group(3);   // may be null
            String rest      = m.group(4) != null ? m.group(4) : "";

            String mappedType = mapType(srcType, precision, from, to);
            if (isLossyConversion(srcType, mappedType.split("\\(")[0].trim(), from, to)) {
                warnings.add("Lossy conversion: " + srcType + " → " + mappedType
                    + " for column " + colName);
            }

            // Rebuild: use target quoting style for identifiers
            String quotedCol = quoteIdentifier(colName, to);
            return "    " + quotedCol + " " + mappedType + rest;
        }

        return line; // return unchanged if pattern doesn't match
    }

    private String adaptCreateTableHeader(String line, DatabaseType to) {
        // Extract schema and table name from the CREATE TABLE line
        Pattern ct = Pattern.compile(
            "(?i)CREATE\\s+TABLE\\s+(?:[\"\\[`]?(\\w+)[\"\\]`]?\\.)?[\"\\[`]?(\\w+)[\"\\]`]?");
        Matcher m = ct.matcher(line);
        if (m.find()) {
            String schema = m.group(1);
            String table  = m.group(2);
            String qualifiedName = schema != null
                ? quoteIdentifier(schema, to) + "." + quoteIdentifier(table, to)
                : quoteIdentifier(table, to);
            return "CREATE TABLE " + qualifiedName + " (";
        }
        return line;
    }

    private String quoteIdentifier(String name, DatabaseType to) {
        return switch (to) {
            case ORACLE     -> "\"" + name.toUpperCase() + "\"";
            case POSTGRESQL -> "\"" + name.toLowerCase() + "\"";
            case MSSQL      -> "[" + name + "]";
        };
    }

    private boolean typeAcceptsPrecision(String targetType) {
        String upper = targetType.toUpperCase();
        return upper.contains("VARCHAR") || upper.contains("CHAR")
            || upper.contains("NUMERIC") || upper.contains("DECIMAL")
            || upper.contains("NVARCHAR") || upper.contains("NCHAR");
    }

    private boolean isLossyConversion(String srcType, String tgtType, DatabaseType from, DatabaseType to) {
        // Known lossy pairs
        Set<String> lossyPairs = Set.of(
            "CLOB→TEXT", "NCLOB→TEXT", "LONG→TEXT",
            "CLOB→NVARCHAR(MAX)", "BLOB→BYTEA", "BLOB→VARBINARY(MAX)",
            "DATE→TIMESTAMP",  // Oracle DATE has time; target DATE may not
            "BOOLEAN→NUMBER(1)", "NUMBER(1)→BOOLEAN"  // semantic change
        );
        return lossyPairs.contains(srcType.toUpperCase() + "→" + tgtType.toUpperCase());
    }

    private Map<String, String> getTypeMap(DatabaseType from, DatabaseType to) {
        String k = key(from, to);
        Map<String, String> map = TYPE_MAPS.get(k);
        if (map == null) {
            throw new MigrationException(
                "Unsupported translation path: " + from + " → " + to);
        }
        return map;
    }

    private static String key(DatabaseType from, DatabaseType to) {
        return from.name() + "→" + to.name();
    }
}
