-- ============================================================
-- Flyway Migration V1 — DIS Application Metadata Schema
-- Database: H2 embedded (app metadata only)
-- Target databases (Oracle / PG / MSSQL) are NOT touched here.
-- ============================================================

-- ── connection_registry ──────────────────────────────────────
-- Mirrors the profiles loaded from YAML files for fast SQL lookup
-- without re-parsing YAML on every request.
-- Populated / refreshed by ConnectionProfileLoader on startup.
-- ────────────────────────────────────────────────────────────
CREATE TABLE IF NOT EXISTS connection_registry (
    id                  VARCHAR(100)    NOT NULL,
    name                VARCHAR(200)    NOT NULL,
    db_type             VARCHAR(20)     NOT NULL,       -- ORACLE | POSTGRESQL | MSSQL
    host                VARCHAR(255)    NOT NULL,
    port                INTEGER         NOT NULL,
    database_name       VARCHAR(200)    NOT NULL,
    service_name        VARCHAR(200),                   -- Oracle service name (nullable)
    schema_name         VARCHAR(200),                   -- default schema (nullable)
    username            VARCHAR(200)    NOT NULL,
    source_file         VARCHAR(500)    NOT NULL,       -- originating YAML file path
    environment         VARCHAR(50),                    -- e.g. production, development
    description         CLOB,
    is_active           BOOLEAN         NOT NULL DEFAULT FALSE,
    created_at          TIMESTAMP       NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at          TIMESTAMP       NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT pk_connection_registry PRIMARY KEY (id)
);

CREATE INDEX IF NOT EXISTS idx_cr_db_type    ON connection_registry (db_type);
CREATE INDEX IF NOT EXISTS idx_cr_is_active  ON connection_registry (is_active);
CREATE INDEX IF NOT EXISTS idx_cr_source     ON connection_registry (source_file);

-- ── query_history ─────────────────────────────────────────────
-- Append-only record of every query executed through DIS.
-- Never updated after insert.
-- ─────────────────────────────────────────────────────────────
CREATE TABLE IF NOT EXISTS query_history (
    id                      BIGINT          NOT NULL AUTO_INCREMENT,
    session_id              VARCHAR(36)     NOT NULL,   -- UUID client session
    connection_id           VARCHAR(100)    NOT NULL,   -- FK → connection_registry.id
    natural_language_query  CLOB            NOT NULL,   -- raw user input
    generated_sql           CLOB,                       -- AI-generated SQL (null for schema tools)
    tool_used               VARCHAR(50),                -- e.g. GET_VALUES, GET_OBJECTS
    status                  VARCHAR(20)     NOT NULL,   -- SUCCESS | PARTIAL | FAILED | PENDING
    execution_time_ms       BIGINT          NOT NULL DEFAULT 0,
    row_count               INTEGER         NOT NULL DEFAULT 0,
    error_message           CLOB,                       -- null on success
    executed_at             TIMESTAMP       NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT pk_query_history PRIMARY KEY (id)
);

CREATE INDEX IF NOT EXISTS idx_qh_session_id    ON query_history (session_id);
CREATE INDEX IF NOT EXISTS idx_qh_connection_id ON query_history (connection_id);
CREATE INDEX IF NOT EXISTS idx_qh_status        ON query_history (status);
CREATE INDEX IF NOT EXISTS idx_qh_executed_at   ON query_history (executed_at DESC);
CREATE INDEX IF NOT EXISTS idx_qh_tool_used     ON query_history (tool_used);

-- ── saved_queries ────────────────────────────────────────────
-- User-bookmarked named queries, re-runnable from the UI.
-- ────────────────────────────────────────────────────────────
CREATE TABLE IF NOT EXISTS saved_queries (
    id                      BIGINT          NOT NULL AUTO_INCREMENT,
    name                    VARCHAR(200)    NOT NULL,
    description             CLOB,
    natural_language_query  CLOB            NOT NULL,
    generated_sql           CLOB            NOT NULL,
    connection_id           VARCHAR(100)    NOT NULL,   -- FK → connection_registry.id
    tags                    CLOB,                       -- JSON array e.g. ["revenue","monthly"]
    usage_count             INTEGER         NOT NULL DEFAULT 0,
    created_at              TIMESTAMP       NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at              TIMESTAMP       NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT pk_saved_queries PRIMARY KEY (id)
);

CREATE INDEX IF NOT EXISTS idx_sq_connection_id ON saved_queries (connection_id);
CREATE INDEX IF NOT EXISTS idx_sq_created_at    ON saved_queries (created_at DESC);
CREATE INDEX IF NOT EXISTS idx_sq_usage_count   ON saved_queries (usage_count DESC);

-- ── migration_jobs ───────────────────────────────────────────
-- Tracks cross-database migration job lifecycle and progress.
-- ────────────────────────────────────────────────────────────
CREATE TABLE IF NOT EXISTS migration_jobs (
    id                      VARCHAR(36)     NOT NULL,   -- UUID
    source_connection_id    VARCHAR(100)    NOT NULL,   -- FK → connection_registry.id
    target_connection_id    VARCHAR(100)    NOT NULL,   -- FK → connection_registry.id
    status                  VARCHAR(20)     NOT NULL,   -- PENDING | RUNNING | COMPLETED | FAILED | ROLLED_BACK
    tables                  CLOB,                       -- JSON array of table names in scope
    total_tables            INTEGER         NOT NULL DEFAULT 0,
    migrated_tables         INTEGER         NOT NULL DEFAULT 0,
    error_log               CLOB,                       -- accumulated error messages
    created_at              TIMESTAMP       NOT NULL DEFAULT CURRENT_TIMESTAMP,
    started_at              TIMESTAMP,                  -- null until RUNNING
    completed_at            TIMESTAMP,                  -- null until terminal state

    CONSTRAINT pk_migration_jobs PRIMARY KEY (id)
);

CREATE INDEX IF NOT EXISTS idx_mj_source_conn   ON migration_jobs (source_connection_id);
CREATE INDEX IF NOT EXISTS idx_mj_target_conn   ON migration_jobs (target_connection_id);
CREATE INDEX IF NOT EXISTS idx_mj_status        ON migration_jobs (status);
CREATE INDEX IF NOT EXISTS idx_mj_created_at    ON migration_jobs (created_at DESC);

-- ── schema_cache ─────────────────────────────────────────────
-- Optional lightweight cache of schema metadata per connection.
-- Populated by GET_OBJECTS / GET_ATTRIBUTES calls; invalidated
-- when the user explicitly refreshes the schema.
-- ─────────────────────────────────────────────────────────────
CREATE TABLE IF NOT EXISTS schema_cache (
    id              BIGINT          NOT NULL AUTO_INCREMENT,
    connection_id   VARCHAR(100)    NOT NULL,           -- FK → connection_registry.id
    schema_name     VARCHAR(200)    NOT NULL,
    object_type     VARCHAR(30)     NOT NULL,           -- TABLE | VIEW | INDEX | SEQUENCE
    object_name     VARCHAR(200)    NOT NULL,
    metadata_json   CLOB,                               -- full metadata as JSON
    cached_at       TIMESTAMP       NOT NULL DEFAULT CURRENT_TIMESTAMP,
    expires_at      TIMESTAMP,                          -- null = never expires

    CONSTRAINT pk_schema_cache PRIMARY KEY (id),
    CONSTRAINT uq_schema_cache UNIQUE (connection_id, schema_name, object_type, object_name)
);

CREATE INDEX IF NOT EXISTS idx_sc_connection_id ON schema_cache (connection_id);
CREATE INDEX IF NOT EXISTS idx_sc_schema_name   ON schema_cache (schema_name);
CREATE INDEX IF NOT EXISTS idx_sc_expires_at    ON schema_cache (expires_at);
