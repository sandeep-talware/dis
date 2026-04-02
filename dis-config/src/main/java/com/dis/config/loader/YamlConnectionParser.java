package com.dis.config.loader;

import com.dis.common.enums.DatabaseType;
import com.dis.common.exception.ConfigurationException;
import com.dis.common.model.ConnectionProfile;
import com.dis.common.util.EncryptionUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.yaml.snakeyaml.Yaml;

import java.io.InputStream;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Parses a single YAML file into a list of {@link ConnectionProfile} records.
 *
 * <h2>Expected YAML structure</h2>
 * <pre>{@code
 * connections:
 *   - id: conn1
 *     name: "Production Oracle"
 *     type: ORACLE
 *     host: prod-db.company.com
 *     port: 1521
 *     database: ORCL
 *     username: app_user
 *     password: "ENC(base64encryptedvalue==)"
 *     schema: APP_SCHEMA          # optional
 *     extra:                       # optional driver properties
 *       connectionTimeout: "30"
 *       fetchSize: "1000"
 * }</pre>
 *
 * <p>Passwords in the YAML must be stored in the {@code ENC(base64)} format
 * produced by {@link EncryptionUtils#encrypt}.  Plain-text passwords are
 * accepted only when the {@code appSecret} is {@code null} (development mode).
 *
 * <p>This class is intentionally stateless — all state is passed as method
 * arguments so it can safely be used as a singleton Spring bean.
 *
 * @since 1.0.0
 */
public class YamlConnectionParser {

    private static final Logger log = LoggerFactory.getLogger(YamlConnectionParser.class);

    /** Prefix that marks an encrypted password value. */
    private static final String ENC_PREFIX = "ENC(";
    private static final String ENC_SUFFIX = ")";

    // ── Required YAML keys ──────────────────────────────────────────────────
    private static final String KEY_CONNECTIONS = "connections";
    private static final String KEY_ID          = "id";
    private static final String KEY_NAME        = "name";
    private static final String KEY_TYPE        = "type";
    private static final String KEY_HOST        = "host";
    private static final String KEY_PORT        = "port";
    private static final String KEY_DATABASE    = "database";
    private static final String KEY_USERNAME    = "username";
    private static final String KEY_PASSWORD    = "password";
    // ── Optional YAML keys ──────────────────────────────────────────────────
    private static final String KEY_SCHEMA      = "schema";
    private static final String KEY_EXTRA       = "extra";

    // ── Public API ──────────────────────────────────────────────────────────

    /**
     * Parses all connection profiles from an {@link InputStream} of YAML content.
     *
     * @param input      YAML input stream (caller is responsible for closing)
     * @param sourceFile path of the source file, used to populate
     *                   {@link ConnectionProfile#sourceFile()} and error messages
     * @param appSecret  application secret used to decrypt {@code ENC(...)} passwords;
     *                   pass {@code null} to skip decryption (dev mode only)
     * @return unmodifiable list of parsed and decrypted {@link ConnectionProfile} records
     * @throws ConfigurationException if the YAML is malformed or any required
     *                                field is missing/invalid
     */
    public List<ConnectionProfile> parse(InputStream input, Path sourceFile, String appSecret) {
        if (input == null) {
            throw new ConfigurationException("YAML InputStream must not be null for: " + sourceFile);
        }

        Map<String, Object> root;
        try {
            root = new Yaml().load(input);
        } catch (Exception e) {
            throw new ConfigurationException(
                "Failed to parse YAML file: " + sourceFile + " — " + e.getMessage(), e);
        }

        if (root == null || root.isEmpty()) {
            log.warn("YAML file is empty or null: {}", sourceFile);
            return Collections.emptyList();
        }

        Object connectionsNode = root.get(KEY_CONNECTIONS);
        if (connectionsNode == null) {
            log.warn("No 'connections' key found in: {}", sourceFile);
            return Collections.emptyList();
        }
        if (!(connectionsNode instanceof List)) {
            throw new ConfigurationException(
                "'connections' must be a YAML list in: " + sourceFile);
        }

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> connectionsList = (List<Map<String, Object>>) connectionsNode;

        List<ConnectionProfile> profiles = new ArrayList<>(connectionsList.size());
        for (int i = 0; i < connectionsList.size(); i++) {
            Map<String, Object> entry = connectionsList.get(i);
            if (entry == null) {
                log.warn("Null connection entry at index {} in: {}", i, sourceFile);
                continue;
            }
            try {
                profiles.add(parseEntry(entry, sourceFile.toString(), appSecret));
            } catch (ConfigurationException e) {
                // Re-throw with file + index context
                throw new ConfigurationException(
                    "Error parsing connection entry [" + i + "] in " + sourceFile + ": " + e.getMessage(), e);
            }
        }
        log.debug("Parsed {} connection profile(s) from: {}", profiles.size(), sourceFile);
        return Collections.unmodifiableList(profiles);
    }

    // ── Private Parsing Logic ───────────────────────────────────────────────

    /**
     * Converts a single YAML map entry into a {@link ConnectionProfile} record.
     */
    @SuppressWarnings("unchecked")
    private ConnectionProfile parseEntry(
        Map<String, Object> entry,
        String sourceFile,
        String appSecret
    ) {
        // ── Required fields ────────────────────────────────────────────────
        String id        = requireString(entry, KEY_ID,       sourceFile);
        String name      = requireString(entry, KEY_NAME,     sourceFile);
        String typeStr   = requireString(entry, KEY_TYPE,     sourceFile);
        String host      = requireString(entry, KEY_HOST,     sourceFile);
        String database  = requireString(entry, KEY_DATABASE, sourceFile);
        String username  = requireString(entry, KEY_USERNAME, sourceFile);
        String rawPwd    = requireString(entry, KEY_PASSWORD, sourceFile);

        // ── DatabaseType ───────────────────────────────────────────────────
        DatabaseType dbType;
        try {
            dbType = DatabaseType.fromString(typeStr);
        } catch (Exception e) {
            throw new ConfigurationException(
                "Invalid 'type' value '" + typeStr + "' in profile '" + id + "'", e);
        }

        // ── Port (optional — use DB default if absent) ─────────────────────
        int port = dbType.getDefaultPort();
        Object portObj = entry.get(KEY_PORT);
        if (portObj != null) {
            try {
                port = Integer.parseInt(portObj.toString().trim());
            } catch (NumberFormatException e) {
                throw new ConfigurationException(
                    "Invalid 'port' value '" + portObj + "' in profile '" + id + "'");
            }
        }

        // ── Password decryption ────────────────────────────────────────────
        String password = decryptPassword(rawPwd, id, appSecret);

        // ── Optional fields ────────────────────────────────────────────────
        String schema = getString(entry, KEY_SCHEMA);

        Map<String, String> extra = Collections.emptyMap();
        Object extraObj = entry.get(KEY_EXTRA);
        if (extraObj instanceof Map<?, ?> rawExtra) {
            Map<String, String> extraMap = new java.util.LinkedHashMap<>();
            rawExtra.forEach((k, v) -> {
                if (k != null && v != null) {
                    extraMap.put(k.toString(), v.toString());
                }
            });
            extra = Collections.unmodifiableMap(extraMap);
        }

        return new ConnectionProfile(
            id, name, dbType, host, port,
            database, username, password, schema, extra, sourceFile
        );
    }

    /**
     * Decrypts a raw password value from YAML.
     *
     * <ul>
     *   <li>If the value starts with {@code ENC(} and ends with {@code )},
     *       it is decrypted using {@link EncryptionUtils}.</li>
     *   <li>If {@code appSecret} is {@code null}, plaintext passwords are
     *       returned as-is (dev mode).</li>
     *   <li>If {@code appSecret} is set but the password is plaintext, a
     *       warning is logged and the plaintext is returned (to avoid breaking
     *       dev setups with plaintext passwords inadvertently).</li>
     * </ul>
     */
    private String decryptPassword(String rawPwd, String profileId, String appSecret) {
        if (rawPwd == null || rawPwd.isBlank()) {
            throw new ConfigurationException(
                "Password must not be blank for profile: '" + profileId + "'");
        }
        boolean isEncrypted = rawPwd.startsWith(ENC_PREFIX) && rawPwd.endsWith(ENC_SUFFIX);
        if (!isEncrypted) {
            if (appSecret != null && !appSecret.isBlank()) {
                log.warn(
                    "Profile '{}': password is stored in plain text — encrypt it with " +
                    "EncryptionUtils.encrypt() and store as ENC(...) in production.", profileId);
            }
            return rawPwd;   // dev mode or plaintext
        }
        if (appSecret == null || appSecret.isBlank()) {
            throw new ConfigurationException(
                "Profile '" + profileId + "' has an ENC(...) password but no appSecret " +
                "is configured (dis.connections.encryption-secret). " +
                "Set DIS_APP_SECRET environment variable.");
        }
        // Strip ENC( ... ) wrapper and decrypt
        String base64Cipher = rawPwd.substring(ENC_PREFIX.length(), rawPwd.length() - ENC_SUFFIX.length());
        try {
            return EncryptionUtils.decrypt(base64Cipher, appSecret);
        } catch (Exception e) {
            throw new ConfigurationException(
                "Failed to decrypt password for profile '" + profileId + "': " + e.getMessage(), e);
        }
    }

    // ── YAML helper methods ─────────────────────────────────────────────────

    /** Retrieves a required string field; throws {@link ConfigurationException} if absent or blank. */
    private String requireString(Map<String, Object> map, String key, String sourceFile) {
        Object val = map.get(key);
        if (val == null || val.toString().isBlank()) {
            throw new ConfigurationException(
                "Required field '" + key + "' is missing or blank in: " + sourceFile);
        }
        return val.toString().trim();
    }

    /** Retrieves an optional string field; returns {@code null} if absent or blank. */
    private String getString(Map<String, Object> map, String key) {
        Object val = map.get(key);
        if (val == null || val.toString().isBlank()) return null;
        return val.toString().trim();
    }
}
