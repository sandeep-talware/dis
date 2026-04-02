package com.dis.config.loader;

import com.dis.config.encryption.CredentialEncryptor;
import com.dis.common.model.ConnectionProfile;
import com.dis.common.enums.DatabaseType;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.*;

import java.io.IOException;
import java.nio.file.*;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Unit tests for YamlConnectionProfileLoader.
 *
 * Uses @TempDir to create actual YAML files at test time.
 * Tests:
 * - loadAll() loads profiles from a valid YAML file
 * - loadAll() decrypts ENC(…) passwords via CredentialEncryptor
 * - loadById() returns present Optional for known id
 * - loadById() returns empty for unknown id
 * - loadAll() on malformed YAML throws ConfigException
 * - loadAll() on empty file returns empty list
 * - Hot-reload: modifying the file and calling reload() reflects new content
 * - Multi-profile YAML file produces correct count of profiles
 */
@DisplayName("ConnectionProfileLoader — unit tests")
class ConnectionProfileLoaderTest {

    @TempDir Path tempDir;
    @Mock CredentialEncryptor mockEncryptor;

    YamlConnectionProfileLoader loader;

    private static final String VALID_YAML = """
        dis:
          connections:
            - id: oracle-prod
              name: Oracle Production
              host: oracle.example.com
              port: 1521
              database: ORCL
              username: hruser
              password: ENC(encryptedPassword123)
              dbType: ORACLE
            - id: pg-dev
              name: PostgreSQL Dev
              host: localhost
              port: 5432
              database: mydb
              username: admin
              password: plainPassword
              dbType: POSTGRESQL
        """;

    private static final String MALFORMED_YAML = """
        dis:
          connections:
            - id: [invalid
              this is not valid YAML :::
        """;

    @BeforeEach
    void setUp() throws IOException {
        MockitoAnnotations.openMocks(this);
        when(mockEncryptor.isEncrypted("ENC(encryptedPassword123)")).thenReturn(true);
        when(mockEncryptor.decrypt("ENC(encryptedPassword123)")).thenReturn("secretPassword");
        when(mockEncryptor.isEncrypted("plainPassword")).thenReturn(false);
        when(mockEncryptor.decrypt("plainPassword")).thenReturn("plainPassword");
    }

    private Path writeYaml(String content) throws IOException {
        Path file = tempDir.resolve("connections.yml");
        Files.writeString(file, content);
        return file;
    }

    // ── loadAll ───────────────────────────────────────────────────────────────

    @Test
    @DisplayName("loadAll() returns all profiles from valid YAML")
    void loadAll_valid_returnsAllProfiles() throws Exception {
        Path file = writeYaml(VALID_YAML);
        loader = new YamlConnectionProfileLoader(file.toString(), mockEncryptor);

        List<ConnectionProfile> profiles = loader.loadAll();

        assertThat(profiles).hasSize(2);
        assertThat(profiles).extracting(ConnectionProfile::id)
                .containsExactlyInAnyOrder("oracle-prod", "pg-dev");
    }

    @Test
    @DisplayName("loadAll() maps dbType enum correctly")
    void loadAll_mapsDbTypeEnum() throws Exception {
        Path file = writeYaml(VALID_YAML);
        loader = new YamlConnectionProfileLoader(file.toString(), mockEncryptor);

        var profiles = loader.loadAll();

        assertThat(profiles.stream()
                .filter(p -> "oracle-prod".equals(p.id()))
                .findFirst()
                .map(ConnectionProfile::dbType))
                .contains(DatabaseType.ORACLE);
    }

    @Test
    @DisplayName("loadAll() decrypts ENC(…) passwords via CredentialEncryptor")
    void loadAll_decryptsEncryptedPassword() throws Exception {
        Path file = writeYaml(VALID_YAML);
        loader = new YamlConnectionProfileLoader(file.toString(), mockEncryptor);

        loader.loadAll();

        verify(mockEncryptor).isEncrypted("ENC(encryptedPassword123)");
        verify(mockEncryptor).decrypt("ENC(encryptedPassword123)");
    }

    @Test
    @DisplayName("loadAll() leaves plain-text passwords unchanged")
    void loadAll_plainPasswordUnchanged() throws Exception {
        Path file = writeYaml(VALID_YAML);
        loader = new YamlConnectionProfileLoader(file.toString(), mockEncryptor);

        List<ConnectionProfile> profiles = loader.loadAll();

        var pgProfile = profiles.stream()
                .filter(p -> "pg-dev".equals(p.id()))
                .findFirst().orElseThrow();
        assertThat(pgProfile.password()).isEqualTo("plainPassword");
        verify(mockEncryptor, never()).decrypt("plainPassword");
    }

    @Test
    @DisplayName("loadAll() on empty YAML file returns empty list")
    void loadAll_emptyFile_emptyList() throws Exception {
        Path file = writeYaml("");
        loader = new YamlConnectionProfileLoader(file.toString(), mockEncryptor);

        assertThat(loader.loadAll()).isEmpty();
    }

    @Test
    @DisplayName("loadAll() on malformed YAML throws ConfigException")
    void loadAll_malformedYaml_throwsConfigException() throws Exception {
        Path file = writeYaml(MALFORMED_YAML);
        loader = new YamlConnectionProfileLoader(file.toString(), mockEncryptor);

        assertThatThrownBy(() -> loader.loadAll())
                .isInstanceOf(com.dis.common.exceptions.ConfigException.class);
    }

    // ── loadById ──────────────────────────────────────────────────────────────

    @Test
    @DisplayName("loadById() returns present Optional for known id")
    void loadById_known_returnsPresent() throws Exception {
        Path file = writeYaml(VALID_YAML);
        loader = new YamlConnectionProfileLoader(file.toString(), mockEncryptor);

        Optional<ConnectionProfile> result = loader.loadById("oracle-prod");

        assertThat(result).isPresent();
        assertThat(result.get().name()).isEqualTo("Oracle Production");
    }

    @Test
    @DisplayName("loadById() returns empty Optional for unknown id")
    void loadById_unknown_returnsEmpty() throws Exception {
        Path file = writeYaml(VALID_YAML);
        loader = new YamlConnectionProfileLoader(file.toString(), mockEncryptor);

        assertThat(loader.loadById("nonexistent-id")).isEmpty();
    }

    // ── hot-reload ────────────────────────────────────────────────────────────

    @Test
    @DisplayName("reload() picks up new content after file is modified")
    void reload_picksUpModifications() throws Exception {
        Path file = writeYaml(VALID_YAML);
        loader = new YamlConnectionProfileLoader(file.toString(), mockEncryptor);
        assertThat(loader.loadAll()).hasSize(2);

        // Add a third profile
        String updated = VALID_YAML + """
              - id: mssql-qa
                name: MSSQL QA
                host: mssql.local
                port: 1433
                database: QaDb
                username: sa
                password: qapass
                dbType: MSSQL
            """;
        Files.writeString(file, updated);
        when(mockEncryptor.isEncrypted("qapass")).thenReturn(false);
        when(mockEncryptor.decrypt("qapass")).thenReturn("qapass");

        loader.reload();

        assertThat(loader.loadAll()).hasSize(3);
    }

    // ── non-existent file ─────────────────────────────────────────────────────

    @Test
    @DisplayName("loadAll() on non-existent file throws ConfigException")
    void loadAll_missingFile_throwsConfigException() {
        loader = new YamlConnectionProfileLoader("/tmp/nonexistent/connections.yml", mockEncryptor);

        assertThatThrownBy(() -> loader.loadAll())
                .isInstanceOf(com.dis.common.exceptions.ConfigException.class);
    }
}
