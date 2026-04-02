package com.dis.common.enums;

/**
 * Logical grouping for tools in the DIS Tool Registry.
 *
 * <p>Used by the UI to organise the tool palette and by the AI prompt
 * builder to narrow the candidate tool list before calling the model.
 *
 * @since 1.0.0
 */
public enum ToolCategory {

    /** Tools that execute or generate SQL SELECT queries. */
    QUERY,

    /** Tools that inspect database schema, objects, and metadata. */
    SCHEMA,

    /** Tools that analyse query plans, statistics, and performance. */
    ANALYSIS,

    /** Tools that read from the H2 query-history store. */
    HISTORY,

    /** Tools that orchestrate cross-database data and schema migration. */
    MIGRATION
}
