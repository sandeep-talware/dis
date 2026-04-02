package com.dis.migration.engine;

import com.dis.adapter.api.DatabaseAdapter;
import com.dis.adapter.api.SchemaExtractor;
import com.dis.common.model.ColumnAttribute;
import com.dis.migration.api.MigrationProgressCallback;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.sql.*;
import java.util.*;
import java.util.stream.Stream;

/**
 * Streams data from a source table to a target table in configurable batches.
 *
 * <h2>Memory model</h2>
 * <p>This class <strong>never</strong> loads an entire table into memory.
 * It uses the source adapter's {@link SchemaExtractor#extractData} method,
 * which returns a lazy {@link Stream} of row batches.  Each batch is a
 * {@code List<Map<String,Object>>} of at most {@code batchSize} rows.
 *
 * <h2>Batch INSERT strategy</h2>
 * <ul>
 *   <li>For each batch, a multi-row {@code INSERT INTO ... VALUES ...} statement
 *       is constructed and executed via the target adapter's {@code executeUpdate}.</li>
 *   <li>Values are escaped using {@link #escapeValue} to prevent injection and
 *       handle nulls, strings, and binary data safely.</li>
 * </ul>
 *
 * <h2>Column mapping</h2>
 * <p>Columns are ordered by their ordinal position from the source schema.
 * The column list is used to build both the INSERT header and the value rows
 * in a consistent order.
 *
 * @since 1.0.0
 */
@Service
public class DataStreamer {

    private static final Logger log = LoggerFactory.getLogger(DataStreamer.class);

    /** Maximum parameter placeholders per INSERT to avoid SQL length limits. */
    private static final int MAX_BATCH_ROWS_PER_INSERT = 500;

    /**
     * Streams all rows from the source table to the target table in batches.
     *
     * <p>Progress events are emitted via the callback after every batch.
     *
     * @param sourceAdapter  adapter connected to the source database
     * @param targetAdapter  adapter connected to the target database
     * @param sourceSchema   source schema name (may be {@code null})
     * @param targetSchema   target schema name (may be {@code null})
     * @param sourceTable    source table name
     * @param targetTable    target table name (may differ after name mapping)
     * @param batchSize      rows per INSERT batch
     * @param callback       progress callback; must not be {@code null}
     * @return total rows successfully transferred
     * @throws com.dis.common.exception.MigrationException on unrecoverable error
     */
    public long streamTable(
        DatabaseAdapter          sourceAdapter,
        DatabaseAdapter          targetAdapter,
        String                   sourceSchema,
        String                   targetSchema,
        String                   sourceTable,
        String                   targetTable,
        int                      batchSize,
        MigrationProgressCallback callback
    ) {
        log.info("Streaming table '{}' → '{}' (batchSize={})", sourceTable, targetTable, batchSize);

        // ── Resolve column order from source schema ─────────────────────────
        List<ColumnAttribute> columns = sourceAdapter.getAttributes(sourceSchema, sourceTable);
        if (columns.isEmpty()) {
            log.warn("No columns found for '{}' — skipping data transfer", sourceTable);
            return 0L;
        }
        List<String> columnNames = columns.stream()
            .sorted(Comparator.comparingInt(ColumnAttribute::ordinalPosition))
            .map(ColumnAttribute::columnName)
            .toList();

        // ── Estimate total rows ─────────────────────────────────────────────
        long estimatedRows = estimateRowCount(sourceAdapter, sourceSchema, sourceTable);
        callback.onTableStart(sourceTable, estimatedRows);
        log.debug("Estimated rows for '{}': {}", sourceTable, estimatedRows);

        // ── Validate source supports streaming ─────────────────────────────
        if (!(sourceAdapter instanceof SchemaExtractor extractor)) {
            throw new com.dis.common.exception.MigrationException(
                "Source adapter does not implement SchemaExtractor for table: " + sourceTable);
        }

        // ── Stream batches ─────────────────────────────────────────────────
        long totalRows = 0L;
        int effectiveBatch = Math.min(batchSize, MAX_BATCH_ROWS_PER_INSERT);

        try (Stream<List<Map<String, Object>>> batchStream =
                extractor.extractData(sourceSchema, sourceTable, effectiveBatch)) {

            for (Iterator<List<Map<String, Object>>> it = batchStream.iterator(); it.hasNext(); ) {
                List<Map<String, Object>> batch = it.next();
                if (batch.isEmpty()) continue;

                String insertSql = buildInsertSql(targetSchema, targetTable, columnNames, batch);
                try {
                    targetAdapter.executeUpdate(insertSql);
                    totalRows += batch.size();
                    callback.onBatchComplete(sourceTable, totalRows, estimatedRows);
                    log.debug("Batch complete for '{}': {} / ~{} rows", sourceTable, totalRows, estimatedRows);
                } catch (Exception e) {
                    log.error("Batch INSERT failed for '{}' at row {}: {}", sourceTable, totalRows, e.getMessage());
                    throw new com.dis.common.exception.MigrationException(
                        "Batch INSERT failed for table '" + sourceTable + "' at row " + totalRows
                        + ": " + e.getMessage(), e);
                }
            }
        } catch (com.dis.common.exception.MigrationException me) {
            throw me; // re-throw migration exceptions unchanged
        } catch (Exception e) {
            throw new com.dis.common.exception.MigrationException(
                "Data streaming failed for table '" + sourceTable + "': " + e.getMessage(), e);
        }

        log.info("Streaming complete for '{}': {} rows transferred", sourceTable, totalRows);
        return totalRows;
    }

    // ── SQL Builder ───────────────────────────────────────────────────────────

    /**
     * Builds a multi-row INSERT statement for the given batch.
     *
     * <p>Format:
     * <pre>
     * INSERT INTO schema.table (col1, col2, col3) VALUES
     * (val1, val2, val3),
     * (val4, val5, val6)
     * </pre>
     */
    private String buildInsertSql(
        String schema, String table,
        List<String> columns,
        List<Map<String, Object>> rows
    ) {
        String qualifiedTable = schema != null ? schema + "." + table : table;
        String columnList     = String.join(", ", columns);

        StringBuilder sb = new StringBuilder();
        sb.append("INSERT INTO ").append(qualifiedTable)
          .append(" (").append(columnList).append(") VALUES\n");

        for (int i = 0; i < rows.size(); i++) {
            Map<String, Object> row = rows.get(i);
            sb.append("(");
            for (int j = 0; j < columns.size(); j++) {
                Object val = row.get(columns.get(j));
                sb.append(escapeValue(val));
                if (j < columns.size() - 1) sb.append(", ");
            }
            sb.append(")");
            if (i < rows.size() - 1) sb.append(",\n");
        }

        return sb.toString();
    }

    /**
     * Converts a Java value to a SQL-safe literal string.
     *
     * <p>Handles:
     * <ul>
     *   <li>{@code null} → {@code NULL}</li>
     *   <li>{@link Number} → numeric literal</li>
     *   <li>{@link Boolean} → {@code 1}/{@code 0} (universally compatible)</li>
     *   <li>Binary ({@code byte[]}) → hex literal {@code X'....'}</li>
     *   <li>String/other → single-quoted, with internal quotes escaped</li>
     * </ul>
     *
     * @param value the Java value to escape
     * @return SQL literal string
     */
    static String escapeValue(Object value) {
        if (value == null)            return "NULL";
        if (value instanceof Number)  return value.toString();
        if (value instanceof Boolean b) return b ? "1" : "0";
        if (value instanceof byte[] bytes) {
            // Hex literal — supported by Oracle, PG, MSSQL
            StringBuilder hex = new StringBuilder("X'");
            for (byte b : bytes) hex.append(String.format("%02X", b));
            hex.append("'");
            return hex.toString();
        }
        // String: escape single quotes by doubling them (standard SQL)
        String str = value.toString().replace("'", "''");
        // Truncate very long strings to prevent SQL overflows
        if (str.length() > 65535) {
            str = str.substring(0, 65535);
            log.warn("Value truncated to 65535 chars during migration (original length: {})", value.toString().length());
        }
        return "'" + str + "'";
    }

    // ── Row Count Estimation ─────────────────────────────────────────────────

    private long estimateRowCount(DatabaseAdapter adapter, String schema, String table) {
        try {
            String qualified = schema != null ? schema + "." + table : table;
            var result = adapter.executeQuery("SELECT COUNT(*) AS cnt FROM " + qualified, null);
            if (result.hasRows()) {
                Object cnt = result.rows().get(0).get("cnt");
                if (cnt instanceof Number n) return n.longValue();
            }
        } catch (Exception e) {
            log.debug("Could not estimate row count for '{}': {}", table, e.getMessage());
        }
        return 0L;
    }
}
