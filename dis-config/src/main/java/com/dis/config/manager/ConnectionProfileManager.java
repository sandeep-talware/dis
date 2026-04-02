package com.dis.config.manager;

import com.dis.common.exception.ConfigurationException;
import com.dis.common.model.ConnectionProfile;
import com.dis.config.loader.ConnectionProfileLoader;
import com.dis.config.model.AppConfig;
import com.dis.config.model.ConnectionProfileSummary;
import com.dis.config.model.ConnectionTestResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.DriverManager;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Spring service that provides the business layer on top of
 * {@link ConnectionProfileLoader}.
 *
 * <h2>Responsibilities</h2>
 * <ul>
 *   <li>Exposes a read-only view of available profiles (via summaries).</li>
 *   <li>Maintains a session-scoped active-profile mapping so multiple
 *       concurrent browser sessions can use different profiles independently.</li>
 *   <li>Performs live connection tests against the target database.</li>
 *   <li>Delegates hot-reload to the underlying {@link ConnectionProfileLoader}.</li>
 * </ul>
 *
 * <h2>Thread safety</h2>
 * The session map ({@code sessionActiveProfile}) is a {@link ConcurrentHashMap}
 * providing O(1) reads without locking.  Profile lookups delegate to the loader
 * which maintains its own volatile index.
 *
 * <h2>Session model</h2>
 * A session is identified by an arbitrary string key (typically a UUID generated
 * by the React frontend and sent in every API request header or body).  The server
 * is stateless except for this mapping, which is kept in memory and cleared on
 * application restart.
 *
 * @since 1.0.0
 */
@Service
public class ConnectionProfileManager {

    private static final Logger log = LoggerFactory.getLogger(ConnectionProfileManager.class);

    /** Heartbeat SQL for connection testing — database-neutral. */
    private static final Map<String, String> HEARTBEAT_SQL = Map.of(
        "ORACLE",     "SELECT 1 FROM DUAL",
        "POSTGRESQL", "SELECT 1",
        "MSSQL",      "SELECT 1"
    );
    private static final String FALLBACK_HEARTBEAT = "SELECT 1";

    /** Test connection timeout in seconds. */
    private static final int TEST_TIMEOUT_SECONDS = 10;

    // ── Dependencies ─────────────────────────────────────────────────────────

    private final ConnectionProfileLoader loader;
    private final AppConfig               appConfig;

    /**
     * Session → active profile ID mapping.
     * Allows different browser sessions to work with different connections
     * simultaneously.
     */
    private final ConcurrentHashMap<String, String> sessionActiveProfileId =
        new ConcurrentHashMap<>();

    // ── Constructor ──────────────────────────────────────────────────────────

    /**
     * Creates the manager with its required dependencies.
     *
     * @param loader    the underlying profile loader (already initialised)
     * @param appConfig bound application configuration
     */
    public ConnectionProfileManager(ConnectionProfileLoader loader, AppConfig appConfig) {
        this.loader    = Objects.requireNonNull(loader,    "loader must not be null");
        this.appConfig = Objects.requireNonNull(appConfig, "appConfig must not be null");
    }

    // ── Profile Discovery ────────────────────────────────────────────────────

    /**
     * Returns the names of all YAML files currently indexed by the loader.
     *
     * @return sorted, unmodifiable set of file names
     *         (e.g. {@code ["office-db.yml", "prod.yml"]})
     */
    public List<String> listAvailableFiles() {
        return List.copyOf(loader.getFileNames()); // already sorted TreeSet
    }

    /**
     * Returns credential-free summaries for all profiles in a specific YAML file.
     *
     * @param fileName the YAML file name (e.g. {@code "office-db.yml"})
     * @return list of summaries; empty if the file has no profiles or is unknown
     */
    public List<ConnectionProfileSummary> listProfilesInFile(String fileName) {
        return loader.getProfilesByFile(fileName).stream()
            .map(ConnectionProfileSummary::from)
            .toList();
    }

    /**
     * Returns summaries of <em>all</em> profiles across all indexed files.
     *
     * @return flat, unmodifiable list of all summaries
     */
    public List<ConnectionProfileSummary> listAllProfiles() {
        return loader.getAllProfilesFlat().stream()
            .map(ConnectionProfileSummary::from)
            .toList();
    }

    /**
     * Returns a summary for a single profile by its ID.
     *
     * @param profileId the profile's unique identifier
     * @return summary, or empty if not found
     */
    public Optional<ConnectionProfileSummary> getSummary(String profileId) {
        return loader.getProfileById(profileId)
            .map(ConnectionProfileSummary::from);
    }

    // ── Active Profile Management (per-session) ──────────────────────────────

    /**
     * Sets the active connection profile for a given session.
     *
     * <p>The profile is resolved immediately so any invalid ID is caught here
     * rather than at query time.  The full {@link ConnectionProfile} (including
     * decrypted password) is returned — the caller should not serialise this
     * to the client.
     *
     * @param sessionId unique identifier of the client session
     * @param profileId the {@link ConnectionProfile#id()} to activate
     * @return the resolved {@link ConnectionProfile} for immediate use
     * @throws ConfigurationException if the profile ID is not found
     */
    public ConnectionProfile activateProfile(String sessionId, String profileId) {
        requireNonBlank(sessionId, "sessionId");
        requireNonBlank(profileId, "profileId");

        ConnectionProfile profile = loader.getProfileById(profileId)
            .orElseThrow(() -> new ConfigurationException(
                "Cannot activate profile — no profile found with id: '" + profileId + "'"));

        sessionActiveProfileId.put(sessionId, profileId);
        log.info("Session '{}' activated profile: {} ({})",
            sessionId, profile.name(), profile.type());
        return profile;
    }

    /**
     * Returns the active {@link ConnectionProfile} for the given session,
     * or {@link Optional#empty()} if the session has not activated a profile.
     *
     * @param sessionId the client session identifier
     * @return optional active profile (with decrypted password)
     */
    public Optional<ConnectionProfile> getActiveProfile(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) return Optional.empty();
        String profileId = sessionActiveProfileId.get(sessionId);
        if (profileId == null) return Optional.empty();
        return loader.getProfileById(profileId);
    }

    /**
     * Returns the active profile for the session, throwing if none is set.
     *
     * @param sessionId the client session identifier
     * @return the active {@link ConnectionProfile}
     * @throws ConfigurationException if no profile is active for this session
     */
    public ConnectionProfile requireActiveProfile(String sessionId) {
        return getActiveProfile(sessionId)
            .orElseThrow(() -> new ConfigurationException(
                "No active connection profile for session '" + sessionId +
                "'. Call POST /api/v1/connections/{id}/activate first."));
    }

    /**
     * Clears the active profile for a session (e.g. on logout or tab close).
     *
     * @param sessionId the session to deactivate
     */
    public void deactivateProfile(String sessionId) {
        if (sessionId == null) return;
        String removed = sessionActiveProfileId.remove(sessionId);
        if (removed != null) {
            log.debug("Deactivated profile for session: {}", sessionId);
        }
    }

    /**
     * Returns the number of sessions that currently have an active profile.
     *
     * @return active session count
     */
    public int getActiveSessionCount() {
        return sessionActiveProfileId.size();
    }

    // ── Hot Reload ────────────────────────────────────────────────────────────

    /**
     * Triggers an immediate reload of all YAML profile files from disk.
     *
     * <p>Active sessions are not disrupted — they continue using the profile
     * reference they resolved before the reload.  However, subsequent calls to
     * {@link #getActiveProfile(String)} will pick up the refreshed version of
     * any profile whose ID is still present after the reload.
     */
    public void refreshProfiles() {
        log.info("Manual profile refresh triggered.");
        loader.reload();
    }

    // ── Profile File Management ───────────────────────────────────────────────

    /**
     * Writes a new {@link ConnectionProfile} into a YAML file.
     *
     * <p>If the file does not exist it is created.  If a profile with the
     * same ID already exists in the file, this method throws rather than
     * silently overwriting.
     *
     * <p><strong>Note:</strong> this method writes the password as-is into the
     * YAML file.  Callers <em>must</em> encrypt the password before calling
     * this method when {@link AppConfig#isEncryptionEnabled()} is {@code true}.
     * Use {@code EncryptionUtils.encrypt(password, appConfig.encryptionSecret())}
     * and wrap the result as {@code ENC(base64)}.
     *
     * @param fileName YAML file name (e.g. {@code "office-db.yml"})
     * @param profile  the profile to append; password must already be encrypted
     * @throws ConfigurationException if a profile with the same ID already exists
     *                                or the file cannot be written
     */
    public void addProfileToFile(String fileName, ConnectionProfile profile) {
        requireNonBlank(fileName, "fileName");
        Objects.requireNonNull(profile, "profile must not be null");

        // Guard: duplicate ID check
        if (loader.getProfileById(profile.id()).isPresent()) {
            throw new ConfigurationException(
                "A profile with id '" + profile.id() + "' already exists. " +
                "Choose a unique id or update the existing entry in the YAML file.");
        }

        java.nio.file.Path dir  = java.nio.file.Paths.get(appConfig.connectionProfilesDir());
        java.nio.file.Path file = dir.resolve(fileName);

        try {
            // Append YAML entry to the file
            String yamlEntry = buildYamlEntry(profile);
            if (!java.nio.file.Files.exists(file)) {
                // New file — write the connections header first
                java.nio.file.Files.writeString(file,
                    "# DIS Connection Profiles\nconnections:\n" + yamlEntry,
                    java.nio.file.StandardOpenOption.CREATE_NEW);
            } else {
                java.nio.file.Files.writeString(file, yamlEntry,
                    java.nio.file.StandardOpenOption.APPEND);
            }
            log.info("Added profile '{}' to file: {}", profile.id(), fileName);
            loader.reload(); // reflect the new profile immediately
        } catch (java.io.IOException e) {
            throw new ConfigurationException(
                "Cannot write profile to file '" + fileName + "': " + e.getMessage(), e);
        }
    }

    // ── Connection Testing ────────────────────────────────────────────────────

    /**
     * Tests the database connection described by the given profile ID by
     * attempting a JDBC connection and executing a lightweight heartbeat query.
     *
     * <p>The test runs synchronously and is subject to a {@value #TEST_TIMEOUT_SECONDS}-second
     * connection timeout.  It does <em>not</em> use the HikariCP pool so it
     * does not consume a pool slot.
     *
     * @param profileId the profile to test
     * @return {@link ConnectionTestResult} with success flag, message, latency, and driver version
     */
    public ConnectionTestResult testConnection(String profileId) {
        requireNonBlank(profileId, "profileId");

        ConnectionProfile profile = loader.getProfileById(profileId)
            .orElseThrow(() -> new ConfigurationException(
                "Cannot test — no profile found with id: '" + profileId + "'"));

        long start = System.currentTimeMillis();
        try {
            Class.forName(profile.type().getDriverClass());
        } catch (ClassNotFoundException e) {
            return ConnectionTestResult.failure(
                "JDBC driver class not found: " + profile.type().getDriverClass() +
                ". Ensure the driver JAR is on the classpath.", e);
        }

        String jdbcUrl = profile.buildJdbcUrl();
        try (Connection conn = DriverManager.getConnection(
            jdbcUrl, profile.username(), profile.password())
        ) {
            conn.setNetworkTimeout(java.util.concurrent.Executors.newSingleThreadExecutor(),
                TEST_TIMEOUT_SECONDS * 1000);

            // Execute database-appropriate heartbeat query
            String heartbeat = HEARTBEAT_SQL.getOrDefault(
                profile.type().name(), FALLBACK_HEARTBEAT);
            try (var stmt = conn.createStatement()) {
                stmt.setQueryTimeout(TEST_TIMEOUT_SECONDS);
                stmt.execute(heartbeat);
            }

            long elapsed = System.currentTimeMillis() - start;
            DatabaseMetaData meta = conn.getMetaData();
            String driverVersion  = meta.getDriverName() + " " + meta.getDriverVersion();

            log.info("Connection test SUCCESS for '{}' in {} ms (driver: {})",
                profileId, elapsed, driverVersion);
            return ConnectionTestResult.ok(elapsed, driverVersion);

        } catch (Exception e) {
            long elapsed = System.currentTimeMillis() - start;
            log.warn("Connection test FAILED for '{}' after {} ms: {}", profileId, elapsed, e.getMessage());
            return ConnectionTestResult.failure("Connection failed: " + e.getMessage(), e);
        }
    }

    // ── Private Helpers ──────────────────────────────────────────────────────

    /**
     * Builds a YAML string fragment representing one connection entry.
     * The password is written as-is — caller must ensure it is encrypted.
     */
    private String buildYamlEntry(ConnectionProfile p) {
        StringBuilder sb = new StringBuilder();
        sb.append("  - id: ").append(p.id()).append("\n");
        sb.append("    name: \"").append(p.name().replace("\"", "\\\"")).append("\"\n");
        sb.append("    type: ").append(p.type().name()).append("\n");
        sb.append("    host: ").append(p.host()).append("\n");
        sb.append("    port: ").append(p.port()).append("\n");
        sb.append("    database: ").append(p.database()).append("\n");
        sb.append("    username: ").append(p.username()).append("\n");
        sb.append("    password: \"").append(p.encryptedPassword()).append("\"\n");
        if (p.schemaName() != null) {
            sb.append("    schema: ").append(p.schemaName()).append("\n");
        }
        if (!p.extraProperties().isEmpty()) {
            sb.append("    extra:\n");
            p.extraProperties().forEach((k, v) ->
                sb.append("      ").append(k).append(": \"").append(v).append("\"\n"));
        }
        return sb.toString();
    }

    private static void requireNonBlank(String value, String fieldName) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("'" + fieldName + "' must not be null or blank");
        }
    }
}
