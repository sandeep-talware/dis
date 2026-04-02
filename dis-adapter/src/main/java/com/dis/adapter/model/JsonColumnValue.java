package com.dis.adapter.model;

import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Wraps a JSON-typed column value detected by {@link com.dis.adapter.util.ResultSetMapper}.
 *
 * <p>When a JDBC column holds JSON text (e.g. a PostgreSQL {@code JSONB} column,
 * an Oracle {@code CLOB} with a JSON check constraint, or an MSSQL column
 * validated with {@code ISJSON}), the ResultSet mapper parses the JSON string
 * and surfaces it as this record alongside pre-extracted path metadata.
 *
 * <p>This allows the React frontend to render JSON columns inline with
 * collapsible nodes rather than showing a raw string blob.
 *
 * @param columnName     Name of the source database column.
 * @param rawValue       The original string value from the JDBC ResultSet.
 * @param parsedJson     Parsed JSON as a Java map (for object roots) or list
 *                       (for array roots), cast to {@code Map<String,Object>}.
 *                       If the root is an array, this field is {@code null}
 *                       and {@link #isJsonArray()} returns {@code true}.
 * @param isJsonArray    {@code true} if the JSON root is an array ({@code [...]}).
 * @param availablePaths Dot-notation paths to all scalar leaf values in the JSON,
 *                       pre-extracted for the AI query context.
 *                       Example: {@code ["user.name", "user.address.city", "tags[0]"]}.
 *
 * @since 1.0.0
 */
public record JsonColumnValue(
    String              columnName,
    Object              rawValue,
    Map<String, Object> parsedJson,        // null when isJsonArray == true
    boolean             isJsonArray,
    List<String>        availablePaths
) {
    /** Compact constructor — wraps collections as unmodifiable. */
    public JsonColumnValue {
        parsedJson     = (parsedJson != null) ? Collections.unmodifiableMap(parsedJson) : null;
        availablePaths = (availablePaths != null)
            ? Collections.unmodifiableList(availablePaths)
            : Collections.emptyList();
    }

    /**
     * Returns {@code true} if the JSON was successfully parsed.
     *
     * @return {@code true} when {@code parsedJson} is non-null or the value is a valid array
     */
    public boolean isParsed() {
        return parsedJson != null || isJsonArray;
    }
}
