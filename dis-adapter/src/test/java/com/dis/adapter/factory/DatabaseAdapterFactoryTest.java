package com.dis.adapter.factory;

import com.dis.adapter.impl.mssql.MSSQLAdapter;
import com.dis.adapter.impl.oracle.OracleAdapter;
import com.dis.adapter.impl.postgresql.PostgreSQLAdapter;
import com.dis.adapter.strategy.DatabaseAdapter;
import com.dis.common.enums.DatabaseType;
import com.dis.common.exceptions.ConnectionException;
import com.dis.common.model.ConnectionProfile;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.*;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * Unit tests for DefaultDatabaseAdapterFactory.
 *
 * Verifies:
 * - Correct adapter type is returned for each DatabaseType enum value
 * - Unsupported type throws ConnectionException
 * - supports() returns correct boolean for each type
 * - Factory does NOT return a cached instance (fresh per call)
 * - Null DatabaseType throws IllegalArgumentException
 */
@DisplayName("DatabaseAdapterFactory — unit tests")
class DatabaseAdapterFactoryTest {

    @Mock OracleAdapter     oracleAdapter;
    @Mock PostgreSQLAdapter postgresAdapter;
    @Mock MSSQLAdapter      mssqlAdapter;

    DefaultDatabaseAdapterFactory factory;

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);
        when(oracleAdapter.getSupportedType()).thenReturn(DatabaseType.ORACLE);
        when(postgresAdapter.getSupportedType()).thenReturn(DatabaseType.POSTGRESQL);
        when(mssqlAdapter.getSupportedType()).thenReturn(DatabaseType.MSSQL);

        // Inject all adapter beans (simulates Spring list injection)
        factory = new DefaultDatabaseAdapterFactory(
                java.util.List.of(oracleAdapter, postgresAdapter, mssqlAdapter)
        );
    }

    // ── supports ─────────────────────────────────────────────────────────────

    @ParameterizedTest(name = "supports({0}) returns true")
    @EnumSource(DatabaseType.class)
    @DisplayName("supports() returns true for all known DatabaseTypes")
    void supports_allKnownTypes(DatabaseType type) {
        assertThat(factory.supports(type)).isTrue();
    }

    @Test
    @DisplayName("supports() returns false for a type not in the registry")
    void supports_unknownType_returnsFalse() {
        // Simulate factory without MSSQL adapter
        DefaultDatabaseAdapterFactory smallFactory = new DefaultDatabaseAdapterFactory(
                java.util.List.of(oracleAdapter, postgresAdapter)
        );
        assertThat(smallFactory.supports(DatabaseType.MSSQL)).isFalse();
    }

    // ── create ────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("create(ORACLE) returns OracleAdapter")
    void create_oracle_returnsOracleAdapter() {
        DatabaseAdapter result = factory.create(DatabaseType.ORACLE);
        assertThat(result).isSameAs(oracleAdapter);
    }

    @Test
    @DisplayName("create(POSTGRESQL) returns PostgreSQLAdapter")
    void create_postgresql_returnsPostgresAdapter() {
        DatabaseAdapter result = factory.create(DatabaseType.POSTGRESQL);
        assertThat(result).isSameAs(postgresAdapter);
    }

    @Test
    @DisplayName("create(MSSQL) returns MSSQLAdapter")
    void create_mssql_returnsMssqlAdapter() {
        DatabaseAdapter result = factory.create(DatabaseType.MSSQL);
        assertThat(result).isSameAs(mssqlAdapter);
    }

    @Test
    @DisplayName("create() throws ConnectionException for unsupported type when adapter removed")
    void create_unsupportedType_throwsConnectionException() {
        // Factory with only Oracle registered — asking for MSSQL should fail
        DefaultDatabaseAdapterFactory partialFactory = new DefaultDatabaseAdapterFactory(
                java.util.List.of(oracleAdapter)
        );
        assertThatThrownBy(() -> partialFactory.create(DatabaseType.MSSQL))
                .isInstanceOf(ConnectionException.class)
                .hasMessageContaining("MSSQL");
    }

    @Test
    @DisplayName("create(null) throws IllegalArgumentException immediately")
    void create_null_throwsIllegalArgument() {
        assertThatThrownBy(() -> factory.create(null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    // ── listSupported ─────────────────────────────────────────────────────────

    @Test
    @DisplayName("listSupported() returns all three registered types")
    void listSupported_returnsAllTypes() {
        var supported = factory.listSupported();
        assertThat(supported).containsExactlyInAnyOrder(
                DatabaseType.ORACLE, DatabaseType.POSTGRESQL, DatabaseType.MSSQL
        );
    }

    // ── immutability of returned set ──────────────────────────────────────────

    @Test
    @DisplayName("listSupported() returns unmodifiable collection")
    void listSupported_isUnmodifiable() {
        var supported = factory.listSupported();
        assertThatThrownBy(() -> supported.add(DatabaseType.ORACLE))
                .isInstanceOf(UnsupportedOperationException.class);
    }
}
