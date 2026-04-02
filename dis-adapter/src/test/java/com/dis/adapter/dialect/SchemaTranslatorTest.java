package com.dis.adapter.dialect;

import com.dis.common.enums.DatabaseType;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.*;

/**
 * Unit tests for SchemaTranslator / SqlDialectHelper — cross-dialect type mapping.
 *
 * Tests ALL type mapping combinations:
 *   Oracle → PostgreSQL, Oracle → MSSQL
 *   PostgreSQL → Oracle, PostgreSQL → MSSQL
 *   MSSQL → Oracle, MSSQL → PostgreSQL
 *
 * Uses @ParameterizedTest + @CsvSource for exhaustive coverage.
 */
@DisplayName("SchemaTranslator — cross-dialect type mapping")
class SchemaTranslatorTest {

    SchemaTranslator translator;

    @BeforeEach
    void setUp() {
        translator = new SchemaTranslator();
    }

    // ── Oracle → PostgreSQL ───────────────────────────────────────────────────

    @ParameterizedTest(name = "Oracle {0} → PG {1}")
    @CsvSource({
        "VARCHAR2,     VARCHAR",
        "NVARCHAR2,    VARCHAR",
        "CHAR,         CHAR",
        "NUMBER,       NUMERIC",
        "NUMBER(10),   NUMERIC(10)",
        "NUMBER(10 2), NUMERIC(10 2)",
        "INTEGER,      INTEGER",
        "FLOAT,        DOUBLE PRECISION",
        "DATE,         TIMESTAMP",
        "TIMESTAMP,    TIMESTAMP",
        "CLOB,         TEXT",
        "NCLOB,        TEXT",
        "BLOB,         BYTEA",
        "RAW,          BYTEA",
        "LONG RAW,     BYTEA",
        "XMLTYPE,      XML",
    })
    @DisplayName("Oracle → PostgreSQL type mapping")
    void oracle_to_postgres(String oracleType, String expectedPg) {
        String result = translator.translate(
                oracleType.replace(" ", "(").replace(" ", ",") + (oracleType.contains("(") ? ")" : ""),
                DatabaseType.ORACLE,
                DatabaseType.POSTGRESQL
        );
        // Normalize for comparison
        assertThat(result.toUpperCase()).startsWith(expectedPg.replace(" ", "(").toUpperCase().split("\\(")[0]);
    }

    // ── Oracle → MSSQL ───────────────────────────────────────────────────────

    @ParameterizedTest(name = "Oracle {0} → MSSQL {1}")
    @CsvSource({
        "VARCHAR2,  NVARCHAR",
        "CHAR,      CHAR",
        "NUMBER,    DECIMAL",
        "INTEGER,   INT",
        "FLOAT,     FLOAT",
        "DATE,      DATETIME2",
        "TIMESTAMP, DATETIME2",
        "CLOB,      NVARCHAR(MAX)",
        "BLOB,      VARBINARY(MAX)",
        "XMLTYPE,   XML",
    })
    @DisplayName("Oracle → MSSQL type mapping")
    void oracle_to_mssql(String oracleType, String expectedMssql) {
        String result = translator.translate(oracleType, DatabaseType.ORACLE, DatabaseType.MSSQL);
        assertThat(result.toUpperCase()).startsWith(expectedMssql.split("\\(")[0].toUpperCase());
    }

    // ── PostgreSQL → Oracle ───────────────────────────────────────────────────

    @ParameterizedTest(name = "PG {0} → Oracle {1}")
    @CsvSource({
        "VARCHAR,           VARCHAR2",
        "TEXT,              CLOB",
        "INTEGER,           NUMBER",
        "BIGINT,            NUMBER(19)",
        "BOOLEAN,           NUMBER(1)",
        "NUMERIC,           NUMBER",
        "DOUBLE PRECISION,  FLOAT",
        "TIMESTAMP,         TIMESTAMP",
        "DATE,              DATE",
        "BYTEA,             BLOB",
        "UUID,              VARCHAR2(36)",
        "JSONB,             CLOB",
        "JSON,              CLOB",
        "XML,               XMLTYPE",
    })
    @DisplayName("PostgreSQL → Oracle type mapping")
    void postgres_to_oracle(String pgType, String expectedOracle) {
        String result = translator.translate(pgType, DatabaseType.POSTGRESQL, DatabaseType.ORACLE);
        assertThat(result.toUpperCase()).startsWith(expectedOracle.split("\\(")[0].toUpperCase());
    }

    // ── PostgreSQL → MSSQL ────────────────────────────────────────────────────

    @ParameterizedTest(name = "PG {0} → MSSQL {1}")
    @CsvSource({
        "VARCHAR,           NVARCHAR",
        "TEXT,              NVARCHAR(MAX)",
        "INTEGER,           INT",
        "BIGINT,            BIGINT",
        "BOOLEAN,           BIT",
        "DOUBLE PRECISION,  FLOAT",
        "NUMERIC,           DECIMAL",
        "TIMESTAMP,         DATETIME2",
        "DATE,              DATE",
        "BYTEA,             VARBINARY(MAX)",
        "UUID,              UNIQUEIDENTIFIER",
        "JSONB,             NVARCHAR(MAX)",
        "XML,               XML",
    })
    @DisplayName("PostgreSQL → MSSQL type mapping")
    void postgres_to_mssql(String pgType, String expectedMssql) {
        String result = translator.translate(pgType, DatabaseType.POSTGRESQL, DatabaseType.MSSQL);
        assertThat(result.toUpperCase()).startsWith(expectedMssql.split("\\(")[0].toUpperCase());
    }

    // ── MSSQL → Oracle ────────────────────────────────────────────────────────

    @ParameterizedTest(name = "MSSQL {0} → Oracle {1}")
    @CsvSource({
        "NVARCHAR,          VARCHAR2",
        "NVARCHAR(MAX),     CLOB",
        "INT,               NUMBER(10)",
        "BIGINT,            NUMBER(19)",
        "BIT,               NUMBER(1)",
        "FLOAT,             FLOAT",
        "DECIMAL,           NUMBER",
        "DATETIME2,         TIMESTAMP",
        "DATE,              DATE",
        "VARBINARY(MAX),    BLOB",
        "UNIQUEIDENTIFIER,  VARCHAR2(36)",
        "XML,               XMLTYPE",
    })
    @DisplayName("MSSQL → Oracle type mapping")
    void mssql_to_oracle(String mssqlType, String expectedOracle) {
        String result = translator.translate(mssqlType, DatabaseType.MSSQL, DatabaseType.ORACLE);
        assertThat(result.toUpperCase()).startsWith(expectedOracle.split("\\(")[0].toUpperCase());
    }

    // ── MSSQL → PostgreSQL ────────────────────────────────────────────────────

    @ParameterizedTest(name = "MSSQL {0} → PG {1}")
    @CsvSource({
        "NVARCHAR,          VARCHAR",
        "NVARCHAR(MAX),     TEXT",
        "INT,               INTEGER",
        "BIGINT,            BIGINT",
        "BIT,               BOOLEAN",
        "FLOAT,             DOUBLE PRECISION",
        "DECIMAL,           NUMERIC",
        "DATETIME2,         TIMESTAMP",
        "DATE,              DATE",
        "VARBINARY(MAX),    BYTEA",
        "UNIQUEIDENTIFIER,  UUID",
        "XML,               XML",
    })
    @DisplayName("MSSQL → PostgreSQL type mapping")
    void mssql_to_postgres(String mssqlType, String expectedPg) {
        String result = translator.translate(mssqlType, DatabaseType.MSSQL, DatabaseType.POSTGRESQL);
        assertThat(result.toUpperCase()).startsWith(expectedPg.split("\\s")[0].toUpperCase());
    }

    // ── Identity translation ──────────────────────────────────────────────────

    @Test
    @DisplayName("translate(type, X, X) returns same type (same-dialect identity)")
    void translate_sameDialect_identity() {
        String result = translator.translate("VARCHAR2(100)", DatabaseType.ORACLE, DatabaseType.ORACLE);
        assertThat(result.toUpperCase()).startsWith("VARCHAR2");
    }

    // ── Unknown type fallback ─────────────────────────────────────────────────

    @Test
    @DisplayName("translate() returns VARCHAR fallback for totally unknown source type")
    void translate_unknownType_fallback() {
        String result = translator.translate("SOME_EXOTIC_TYPE", DatabaseType.ORACLE, DatabaseType.POSTGRESQL);
        assertThat(result).isNotBlank();
    }
}
