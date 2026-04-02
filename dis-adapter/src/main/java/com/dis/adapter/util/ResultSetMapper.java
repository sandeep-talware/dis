package com.dis.adapter.util;

import com.dis.adapter.model.JsonColumnValue;
import com.dis.common.util.JsonUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.Reader;
import java.math.BigDecimal;
import java.sql.*;
import java.time.*;
import java.util.*;

/**
 * Maps a JDBC {@link ResultSet} to a {@code List<Map<String,Object>>} with:
 * <ul>
 *   <li>Proper handling of every common JDBC type (BLOB, CLOB, Timestamp, etc.)</li>
 *   <li>Automatic detection and parsing of JSON-valued columns</li>
 *   <li>Null-safe value extraction</li>
 *   <li>Column name normalisation (preserves original casing)</li>
 * </ul>
 *
 * <p>JSON detection heuristic: a {@code VARCHAR}, {@code CLOB}, {@code NVARCHAR},
 * or {@code LONGVARCHAR} value is treated as JSON if:
 * <ul>
 *   <li>It trims to start with {@code {} or {@code [}; AND</li>
 *   <li>{@link JsonUtils#isValidJson(String)} returns {@code true}.</li>
 * </ul>
 * Detected JSON values are stored as {@link JsonColumnValue} instances in the row map,
 * which the REST serialiser converts to nested JSON objects in the HTTP response.
 *
 * @since 1.0.0
 */
public final class ResultSetMapper {

    private static final Logger log = LoggerFactory.getLogger(ResultSetMapper.class);

    /** Maximum characters read from CLOB / NCLOB columns to avoid OOM on huge values. */
    private static final int MAX_CLOB_CHARS = 1_000_000;

    /** Maximum bytes read from BLOB columns. */
    private static final int MAX_BLOB_BYTES = 10 * 1024 * 1024; // 10 MB

    private ResultSetMapper() {}

    // ── Public API ───────────────────────────────────────────────────────────

    /**
     * Maps all rows in the given {@link ResultSet} to a list of column-name → value maps.
     *
     * <p>Column names are taken from {@link ResultSetMetaData#getColumnLabel} (which
     * respects SQL {@code AS} aliases) and used as map keys exactly as returned by
     * the driver — no case conversion.
     *
     * @param rs the open ResultSet positioned before the first row
     * @return ordered list of row maps; empty list if the ResultSet contains no rows
     * @throws SQLException if the ResultSet cannot be read
     */
    public static List<Map<String, Object>> mapAll(ResultSet rs) throws SQLException {
        ResultSetMetaData meta = rs.getMetaData();
        int colCount = meta.getColumnCount();
        List<String> columnNames = extractColumnNames(meta, colCount);
        int[] columnTypes = extractColumnTypes(meta, colCount);

        List<Map<String, Object>> rows = new ArrayList<>();
        while (rs.next()) {
            rows.add(mapRow(rs, columnNames, columnTypes, colCount));
        }
        return rows;
    }

    /**
     * Extracts an ordered list of column names from a {@link ResultSet}.
     * Delegates to {@link #mapAll(ResultSet)} and returns only the names from
     * the first row's key set (preserving insertion order).
     *
     * @param rs the open ResultSet
     * @return ordered column names matching the SELECT list
     * @throws SQLException if metadata cannot be read
     */
    public static List<String> extractColumnNames(ResultSet rs) throws SQLException {
        ResultSetMetaData meta = rs.getMetaData();
        return extractColumnNames(meta, meta.getColumnCount());
    }

    // ── Row Mapping ──────────────────────────────────────────────────────────

    /**
     * Maps a single current row of the ResultSet to a {@code LinkedHashMap}
     * (preserving column declaration order).
     */
    private static Map<String, Object> mapRow(
        ResultSet rs,
        List<String> columnNames,
        int[] columnTypes,
        int colCount
    ) throws SQLException {
        Map<String, Object> row = new LinkedHashMap<>(colCount * 2);
        for (int i = 1; i <= colCount; i++) {
            String colName = columnNames.get(i - 1);
            Object value   = extractValue(rs, i, columnTypes[i - 1]);
            row.put(colName, value);
        }
        return Collections.unmodifiableMap(row);
    }

    // ── Value Extraction ─────────────────────────────────────────────────────

    /**
     * Extracts and converts a single column value from the current ResultSet row.
     *
     * <p>Type mapping strategy:
     * <ol>
     *   <li>Check for SQL NULL first (all paths).</li>
     *   <li>Dispatch on {@link Types} constant for known types.</li>
     *   <li>Fall back to {@link ResultSet#getObject} for unknown types.</li>
     *   <li>Apply JSON detection on string-like types.</li>
     * </ol>
     */
    private static Object extractValue(ResultSet rs, int colIndex, int sqlType) throws SQLException {
        return switch (sqlType) {

            // ── Integer types ───────────────────────────────────────────────
            case Types.TINYINT, Types.SMALLINT, Types.INTEGER -> {
                int v = rs.getInt(colIndex);
                yield rs.wasNull() ? null : v;
            }
            case Types.BIGINT -> {
                long v = rs.getLong(colIndex);
                yield rs.wasNull() ? null : v;
            }

            // ── Floating point ──────────────────────────────────────────────
            case Types.FLOAT, Types.REAL -> {
                float v = rs.getFloat(colIndex);
                yield rs.wasNull() ? null : v;
            }
            case Types.DOUBLE -> {
                double v = rs.getDouble(colIndex);
                yield rs.wasNull() ? null : v;
            }

            // ── Exact numeric ───────────────────────────────────────────────
            case Types.NUMERIC, Types.DECIMAL -> {
                BigDecimal v = rs.getBigDecimal(colIndex);
                // Return as long/int when scale == 0 for cleaner JSON
                if (v != null && v.scale() == 0) {
                    try { yield v.longValueExact(); }
                    catch (ArithmeticException ignored) { yield v; }
                }
                yield v;
            }

            // ── Boolean ─────────────────────────────────────────────────────
            case Types.BOOLEAN, Types.BIT -> {
                boolean v = rs.getBoolean(colIndex);
                yield rs.wasNull() ? null : v;
            }

            // ── Date / Time ─────────────────────────────────────────────────
            case Types.DATE -> {
                Date d = rs.getDate(colIndex);
                yield (d != null) ? d.toLocalDate().toString() : null;
            }
            case Types.TIME -> {
                Time t = rs.getTime(colIndex);
                yield (t != null) ? t.toLocalTime().toString() : null;
            }
            case Types.TIMESTAMP, Types.TIMESTAMP_WITH_TIMEZONE -> {
                Timestamp ts = rs.getTimestamp(colIndex);
                yield (ts != null) ? ts.toInstant().toString() : null;
            }

            // ── String types — JSON detection applied ────────────────────────
            case Types.CHAR, Types.VARCHAR, Types.NCHAR, Types.NVARCHAR,
                 Types.LONGVARCHAR, Types.LONGNVARCHAR -> {
                String s = rs.getString(colIndex);
                yield (s != null) ? tryParseJson(s, rs.getMetaData().getColumnLabel(colIndex)) : null;
            }

            // ── CLOB / NCLOB ─────────────────────────────────────────────────
            case Types.CLOB, Types.NCLOB -> {
                yield extractClob(rs, colIndex);
            }

            // ── BLOB ──────────────────────────────────────────────────────────
            case Types.BLOB, Types.BINARY, Types.VARBINARY, Types.LONGVARBINARY -> {
                yield extractBlob(rs, colIndex);
            }

            // ── Array ─────────────────────────────────────────────────────────
            case Types.ARRAY -> {
                Array arr = rs.getArray(colIndex);
                if (arr == null) yield null;
                try {
                    Object[] elements = (Object[]) arr.getArray();
                    yield elements != null ? Arrays.asList(elements) : null;
                } finally {
                    arr.free();
                }
            }

            // ── Other / Fallback ──────────────────────────────────────────────
            default -> {
                Object obj = rs.getObject(colIndex);
                if (obj instanceof String s) {
                    yield tryParseJson(s, rs.getMetaData().getColumnLabel(colIndex));
                }
                yield obj;
            }
        };
    }

    // ── CLOB Extraction ──────────────────────────────────────────────────────

    private static Object extractClob(ResultSet rs, int colIndex) throws SQLException {
        Clob clob = rs.getClob(colIndex);
        if (clob == null) return null;
        try {
            long length = Math.min(clob.length(), MAX_CLOB_CHARS);
            String text = clob.getSubString(1, (int) length);
            String colName;
            try { colName = rs.getMetaData().getColumnLabel(colIndex); }
            catch (SQLException e) { colName = "col_" + colIndex; }
            return tryParseJson(text, colName);
        } finally {
            clob.free();
        }
    }

    // ── BLOB Extraction ──────────────────────────────────────────────────────

    private static Object extractBlob(ResultSet rs, int colIndex) throws SQLException {
        Blob blob = rs.getBlob(colIndex);
        if (blob == null) return null;
        try {
            long length = Math.min(blob.length(), MAX_BLOB_BYTES);
            byte[] bytes = blob.getBytes(1, (int) length);
            return bytes != null ? Base64.getEncoder().encodeToString(bytes) : null;
        } finally {
            blob.free();
        }
    }

    // ── JSON Detection and Parsing ───────────────────────────────────────────

    /**
     * Attempts to detect and parse a string value as JSON.
     *
     * <p>Returns a {@link JsonColumnValue} if the string is valid JSON,
     * or the raw string otherwise.
     *
     * @param raw        the raw string value from the ResultSet
     * @param columnName used to populate {@link JsonColumnValue#columnName()}
     * @return {@link JsonColumnValue} or the original {@code String}
     */
    @SuppressWarnings("unchecked")
    static Object tryParseJson(String raw, String columnName) {
        if (raw == null || raw.isBlank()) return raw;
        String trimmed = raw.trim();
        // Quick heuristic: JSON starts with { or [
        if (!trimmed.startsWith("{") && !trimmed.startsWith("[")) return raw;
        if (!JsonUtils.isValidJson(trimmed)) return raw;

        try {
            Object parsed = JsonUtils.fromJson(trimmed, Object.class);
            boolean isArray = parsed instanceof List;

            Map<String, Object> parsedMap = isArray ? null : (Map<String, Object>) parsed;
            List<String> paths = extractLeafPaths(trimmed);

            return new JsonColumnValue(columnName, raw, parsedMap, isArray, paths);
        } catch (Exception e) {
            log.trace("JSON parse attempt failed for column '{}': {}", columnName, e.getMessage());
            return raw;
        }
    }

    /**
     * Extracts dot-notation paths to all scalar leaf values in a JSON string.
     * Used to populate {@link JsonColumnValue#availablePaths()}.
     */
    private static List<String> extractLeafPaths(String json) {
        try {
            Map<String, Object> flat = JsonUtils.flattenNestedJson(json);
            return new ArrayList<>(flat.keySet());
        } catch (Exception e) {
            return Collections.emptyList();
        }
    }

    // ── Metadata Helpers ─────────────────────────────────────────────────────

    private static List<String> extractColumnNames(ResultSetMetaData meta, int colCount)
        throws SQLException {
        List<String> names = new ArrayList<>(colCount);
        for (int i = 1; i <= colCount; i++) {
            String label = meta.getColumnLabel(i);
            names.add((label != null && !label.isBlank()) ? label : meta.getColumnName(i));
        }
        return names;
    }

    private static int[] extractColumnTypes(ResultSetMetaData meta, int colCount)
        throws SQLException {
        int[] types = new int[colCount + 1];
        for (int i = 1; i <= colCount; i++) {
            types[i] = meta.getColumnType(i);
        }
        return types;
    }
}
