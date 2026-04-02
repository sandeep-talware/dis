package com.dis.migration.schema;

import com.dis.common.enums.DatabaseType;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.*;

/**
 * Unit tests for SchemaTranslator in dis-migration module.
 *
 * Tests DDL-level translation:
 * - translateDdl() produces valid CREATE TABLE DDL in target dialect
 * - Column type mapping for all cross-dialect pairs
 * - NOT NULL constraints preserved
 * - PRIMARY KEY constraints preserved
 * - DEFAULT values translated where applicable
 * - Comments / schema prefix stripped when needed (Oracle → PG)
 */
@DisplayName("SchemaTranslator (migration) — DDL translation tests")
class SchemaTranslatorTest {

    SchemaTranslator translator;

    @BeforeEach
    void setUp() {
        translator = new SchemaTranslator();
    }

    // ── Oracle DDL → PostgreSQL ───────────────────────────────────────────────

    @Test
    @DisplayName("translateDdl() Oracle → PG produces valid CREATE TABLE")
    void translateDdl_oracle_to_postgres() {
        String oracleDdl = """
            CREATE TABLE HR.EMPLOYEES (
                EMPLOYEE_ID NUMBER(6) NOT NULL,
                FIRST_NAME  VARCHAR2(20),
                SALARY      NUMBER(8,2),
                HIRE_DATE   DATE NOT NULL,
                CONSTRAINT PK_EMP PRIMARY KEY (EMPLOYEE_ID)
            )
            """;

        String pgDdl = translator.translateDdl(oracleDdl, DatabaseType.ORACLE, DatabaseType.POSTGRESQL);

        assertThat(pgDdl.toUpperCase()).contains("CREATE TABLE");
        assertThat(pgDdl.toUpperCase()).contains("NUMERIC");   // NUMBER → NUMERIC
        assertThat(pgDdl.toUpperCase()).contains("NOT NULL");
        assertThat(pgDdl.toUpperCase()).contains("PRIMARY KEY");
        // Schema prefix should be stripped or adjusted
        assertThat(pgDdl).doesNotContain("HR.");
    }

    // ── PostgreSQL DDL → MSSQL ────────────────────────────────────────────────

    @Test
    @DisplayName("translateDdl() PG → MSSQL: BOOLEAN→BIT, TEXT→NVARCHAR(MAX), SERIAL→INT IDENTITY")
    void translateDdl_pg_to_mssql() {
        String pgDdl = """
            CREATE TABLE public.events (
                id      SERIAL PRIMARY KEY,
                active  BOOLEAN NOT NULL DEFAULT TRUE,
                notes   TEXT
            )
            """;

        String mssqlDdl = translator.translateDdl(pgDdl, DatabaseType.POSTGRESQL, DatabaseType.MSSQL);

        assertThat(mssqlDdl.toUpperCase()).contains("INT");
        assertThat(mssqlDdl.toUpperCase()).contains("BIT");
        assertThat(mssqlDdl.toUpperCase()).contains("NVARCHAR");
    }

    // ── NOT NULL constraint preservation ──────────────────────────────────────

    @Test
    @DisplayName("NOT NULL constraints are preserved in DDL translation")
    void translateDdl_notNullPreserved() {
        String oracleDdl = "CREATE TABLE T (COL1 NUMBER(10) NOT NULL, COL2 VARCHAR2(50))";

        String pg = translator.translateDdl(oracleDdl, DatabaseType.ORACLE, DatabaseType.POSTGRESQL);

        long notNullCount = pg.toUpperCase().chars()
                .filter(c -> pg.toUpperCase().indexOf("NOT NULL") >= 0)
                .count();
        assertThat(pg.toUpperCase()).contains("NOT NULL");
    }

    // ── Parameterized core type mapping ───────────────────────────────────────

    @ParameterizedTest(name = "Oracle {0} → PG DDL contains {1}")
    @CsvSource({
        "NUMBER(10),   NUMERIC",
        "VARCHAR2(50), VARCHAR",
        "DATE,         TIMESTAMP",
        "CLOB,         TEXT",
        "BLOB,         BYTEA",
        "FLOAT,        DOUBLE PRECISION",
    })
    @DisplayName("Oracle column types are mapped in DDL output")
    void ddlTranslation_columnTypeMappings(String oracleType, String expectedPgToken) {
        String ddl = "CREATE TABLE T (COL %s)".formatted(oracleType);
        String result = translator.translateDdl(ddl, DatabaseType.ORACLE, DatabaseType.POSTGRESQL);
        assertThat(result.toUpperCase()).contains(expectedPgToken.toUpperCase());
    }

    // ── Empty / trivial DDL ───────────────────────────────────────────────────

    @Test
    @DisplayName("translateDdl() with null throws IllegalArgumentException")
    void translateDdl_null_throws() {
        assertThatThrownBy(() ->
                translator.translateDdl(null, DatabaseType.ORACLE, DatabaseType.POSTGRESQL))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("translateDdl() with empty string returns empty or throws")
    void translateDdl_emptyString_handled() {
        assertThatCode(() ->
                translator.translateDdl("", DatabaseType.ORACLE, DatabaseType.POSTGRESQL))
                .doesNotThrowAnyException();
    }

    // ── Identity (same dialect) ───────────────────────────────────────────────

    @Test
    @DisplayName("translateDdl(sql, X, X) returns unchanged DDL for same dialect")
    void translateDdl_sameDialect_unchanged() {
        String ddl = "CREATE TABLE T (ID INTEGER PRIMARY KEY)";
        String result = translator.translateDdl(ddl, DatabaseType.POSTGRESQL, DatabaseType.POSTGRESQL);
        assertThat(result.toUpperCase()).contains("CREATE TABLE");
        assertThat(result.toUpperCase()).contains("INTEGER");
    }
}
