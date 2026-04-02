-- ============================================================
-- Flyway Migration: V1__init_h2_schema.sql
-- H2 embedded database — DIS application metadata schema
-- ============================================================

-- ── Connection Registry ──────────────────────────────────────
-- Tracks all registered connection profiles loaded from YAML.
-- Mirrors the content of the active connections/*.yml file
-- for fast lookup without re-parsing YAML on every request.
CREATE TABLE IF NOT EXISTS connection_registry (
    id              VARCHAR(100)    NOT NULL PRIMARY KEY,
    profile_file    VARCHAR(500)    NOT NULL,       -- Source YAML file path
    name            VARCHAR(200)    NOT NULL,
    db_type         VARCHAR(20)     NOT NULL,       -- ORACLE | POSTGRESQL | MSSQL
    host            VARCHAR(255)    NOT NULL,
    port            INTEGER         NOT NULL,
    database_name   VARCHAR(200),
    service_name    VARCHAR(200),
    username        VARCHAR(200)    NOT NULL,
    environment     VARCHAR(50),
    team            VARCHAR(100),
    description     CLOB,
    is_active       BOOLEAN         NOT NULL DEFAULT FALSE,
    created_at      TIMESTAMP       NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at      TIMESTAMP       NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- ── Query History ────────────────────────────────────────────
-- Stores every AI-generated and manual query executed through DIS.
CREATE TABLE IF NOT EXISTS query_history (
    id                  BIGINT          NOT NULL PRIMARY KEY AUTO_INCREMENT,
    connection_id       VARCHAR(100)    NOT NULL,   -- FK to connection_registry.id
    session_id          VARCHAR(36)     NOT NULL,   -- UUID of the user session
    user_prompt         CLOB,                       -- Original natural language input
    generated_sql       CLOB            NOT NULL,   -- SQL executed against target DB
    intent_json         CLOB,                       -- JSON IR produced by AI intent engine
    tool_name           VARCHAR(100),               -- Tool that executed the query
    rows_returned       INTEGER,
    execution_time_ms   BIGINT,
    status              VARCHAR(20)     NOT NULL DEFAULT 'PENDING',  -- PENDING | SUCCESS | ERROR
    error_message       CLOB,
    is_saved            BOOLEAN         NOT NULL DEFAULT FALSE,
    created_at          TIMESTAMP       NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT fk_qh_connection
        FOREIGN KEY (connection_id) REFERENCES connection_registry(id)
        ON DELETE CASCADE
);

-- ── Saved Queries ────────────────────────────────────────────
-- User-bookmarked / named queries for quick re-execution.
CREATE TABLE IF NOT EXISTS saved_query (
    id              BIGINT          NOT NULL PRIMARY KEY AUTO_INCREMENT,
    name            VARCHAR(200)    NOT NULL,
    description     CLOB,
    connection_id   VARCHAR(100)    NOT NULL,
    sql_text        CLOB            NOT NULL,
    tags            VARCHAR(500),               -- Comma-separated tags
    is_public       BOOLEAN         NOT NULL DEFAULT FALSE,
    created_by      VARCHAR(100),
    created_at      TIMESTAMP       NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at      TIMESTAMP       NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT fk_sq_connection
        FOREIGN KEY (connection_id) REFERENCES connection_registry(id)
        ON DELETE CASCADE
);

-- ── Migration Jobs ───────────────────────────────────────────
-- Tracks cross-database migration runs.
CREATE TABLE IF NOT EXISTS migration_job (
    id              VARCHAR(36)     NOT NULL PRIMARY KEY,    -- UUID
    name            VARCHAR(200)    NOT NULL,
    source_conn_id  VARCHAR(100)    NOT NULL,
    target_conn_id  VARCHAR(100)    NOT NULL,
    status          VARCHAR(30)     NOT NULL DEFAULT 'CREATED',
    -- CREATED | RUNNING | COMPLETED | FAILED | CANCELLED
    total_tables    INTEGER         DEFAULT 0,
    completed_tables INTEGER        DEFAULT 0,
    total_rows      BIGINT          DEFAULT 0,
    transferred_rows BIGINT         DEFAULT 0,
    error_message   CLOB,
    started_at      TIMESTAMP,
    completed_at    TIMESTAMP,
    created_at      TIMESTAMP       NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- ── Indexes ──────────────────────────────────────────────────
CREATE INDEX IF NOT EXISTS idx_qh_connection    ON query_history(connection_id);
CREATE INDEX IF NOT EXISTS idx_qh_session       ON query_history(session_id);
CREATE INDEX IF NOT EXISTS idx_qh_created       ON query_history(created_at DESC);
CREATE INDEX IF NOT EXISTS idx_qh_status        ON query_history(status);
CREATE INDEX IF NOT EXISTS idx_sq_connection    ON saved_query(connection_id);
CREATE INDEX IF NOT EXISTS idx_mj_source        ON migration_job(source_conn_id);
CREATE INDEX IF NOT EXISTS idx_mj_target        ON migration_job(target_conn_id);
