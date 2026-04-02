package com.dis.adapter.api;

import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * Supplementary interface implemented by adapters that support the migration
 * pipeline.
 *
 * <p>While {@link DatabaseAdapter} covers runtime query execution,
 * {@code SchemaExtractor} handles the migration-specific operations of
 * extracting DDL statements and streaming bulk data from a source database.
 *
 * <p>All three concrete adapters ({@code OracleAdapter}, {@code PostgreSQLAdapter},
 * {@code MSSQLAdapter}) implement both {@link DatabaseAdapter} and this interface.
 * The migration engine casts to {@code SchemaExtractor} when needed.
 *
 * @since 1.0.0
 */
public interface SchemaExtractor {

    /**
     * Extracts a {@code CREATE TABLE} DDL statement for the given table
     * in the target database's native dialect.
     *
     * <p>The returned DDL is <em>not</em> translated — it reflects exactly
     * what the source database would produce.  Use
     * {@link com.dis.migration.schema.SchemaTranslator} to convert it to
     * the target dialect.
     *
     * @param schema schema/owner name
     * @param table  table name
     * @return DDL string including column definitions, PKs, and NOT NULL constraints
     * @throws com.dis.common.exception.QueryExecutionException if extraction fails
     */
    String extractCreateTableDdl(String schema, String table);

    /**
     * Extracts {@code CREATE INDEX} DDL statements for all indexes on a table.
     *
     * @param schema schema/owner name
     * @param table  table name
     * @return list of DDL statements (one per index); empty list if no indexes
     */
    List<String> extractIndexDdl(String schema, String table);

    /**
     * Extracts {@code ALTER TABLE ... ADD CONSTRAINT} DDL statements for all
     * foreign-key constraints on a table.
     *
     * @param schema schema/owner name
     * @param table  table name
     * @return list of FK DDL statements; empty list if no FKs
     */
    List<String> extractForeignKeyDdl(String schema, String table);

    /**
     * Streams data from a table in batches for bulk migration.
     *
     * <p>Returns a lazy {@link Stream} of row batches.  Each batch is a
     * {@code List<Map<String,Object>>} where the map keys are column names
     * (in declaration order) and values are Java objects from the JDBC ResultSet.
     *
     * <p>The caller is responsible for closing the stream after processing
     * ({@code try-with-resources} is recommended).
     *
     * @param schema    schema/owner name
     * @param table     table name
     * @param batchSize number of rows per batch
     * @return lazy stream of row batches; never {@code null}
     */
    Stream<List<Map<String, Object>>> extractData(String schema, String table, int batchSize);
}
