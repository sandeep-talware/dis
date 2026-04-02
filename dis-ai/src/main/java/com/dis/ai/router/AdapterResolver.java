package com.dis.ai.router;

import com.dis.adapter.api.DatabaseAdapter;
import com.dis.adapter.api.DatabaseAdapterFactory;
import com.dis.common.exception.ConfigurationException;
import com.dis.common.model.ConnectionProfile;
import com.dis.config.manager.ConnectionProfileManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.Objects;
import java.util.Optional;

/**
 * Resolves the correct {@link DatabaseAdapter} for a given connection ID or session.
 *
 * <h2>Resolution order</h2>
 * <ol>
 *   <li>If {@code connectionId} is provided, look it up in
 *       {@link ConnectionProfileManager}.</li>
 *   <li>Otherwise, use the session's active profile via
 *       {@link ConnectionProfileManager#getActiveProfile(String)}.</li>
 *   <li>Pass the resolved {@link ConnectionProfile} to
 *       {@link DatabaseAdapterFactory#create(ConnectionProfile)} which handles
 *       pool caching.</li>
 * </ol>
 *
 * <p>This service acts as a bridge between the AI routing layer and the
 * adapter factory, keeping the {@link ToolRouter} free of direct factory
 * dependencies.
 *
 * @since 1.0.0
 */
@Service
public class AdapterResolver {

    private static final Logger log = LoggerFactory.getLogger(AdapterResolver.class);

    private final ConnectionProfileManager profileManager;
    private final DatabaseAdapterFactory   adapterFactory;

    public AdapterResolver(
        ConnectionProfileManager profileManager,
        DatabaseAdapterFactory   adapterFactory
    ) {
        this.profileManager = Objects.requireNonNull(profileManager);
        this.adapterFactory = Objects.requireNonNull(adapterFactory);
    }

    // ── Public API ────────────────────────────────────────────────────────────

    /**
     * Resolves a {@link DatabaseAdapter} for the given connection ID.
     *
     * @param connectionId the {@link ConnectionProfile#id()} to resolve
     * @return ready-to-use adapter backed by a HikariCP pool
     * @throws ConfigurationException if the connection profile is not found
     */
    public DatabaseAdapter resolve(String connectionId) {
        if (connectionId == null || connectionId.isBlank()) {
            throw new ConfigurationException(
                "connectionId is required to resolve a database adapter");
        }
        ConnectionProfile profile = profileManager
            .listAllProfiles().stream()
            .filter(s -> s.id().equals(connectionId))
            .findFirst()
            .map(summary -> profileManager.listAllProfiles().stream()
                .filter(s2 -> s2.id().equals(connectionId))
                .findFirst()
                .orElse(null))
            .orElse(null);

        // Use the loader directly for the full profile with decrypted password
        ConnectionProfile fullProfile = findFullProfile(connectionId)
            .orElseThrow(() -> new ConfigurationException(
                "No connection profile found with id: '" + connectionId + "'"));

        log.debug("Resolved adapter for connection: '{}' ({})",
            fullProfile.id(), fullProfile.type());
        return adapterFactory.create(fullProfile);
    }

    /**
     * Resolves the active adapter for a session, using the session's active profile.
     *
     * @param sessionId the client session ID
     * @return ready-to-use adapter
     * @throws ConfigurationException if no profile is active for this session
     */
    public DatabaseAdapter resolveForSession(String sessionId) {
        ConnectionProfile profile = profileManager.requireActiveProfile(sessionId);
        return adapterFactory.create(profile);
    }

    /**
     * Resolves an adapter, preferring the explicit {@code connectionId} if provided,
     * falling back to the session's active profile.
     *
     * @param connectionId optional explicit connection ID from tool parameters
     * @param sessionId    client session ID
     * @return ready-to-use adapter
     * @throws ConfigurationException if neither a connection ID nor active profile is available
     */
    public DatabaseAdapter resolvePreferExplicit(String connectionId, String sessionId) {
        if (connectionId != null && !connectionId.isBlank()) {
            return resolve(connectionId);
        }
        return resolveForSession(sessionId);
    }

    /**
     * Returns the resolved {@link ConnectionProfile} without creating an adapter.
     * Useful for metadata operations that don't need a pool.
     *
     * @param connectionId connection profile ID
     * @return the full connection profile
     * @throws ConfigurationException if not found
     */
    public ConnectionProfile resolveProfile(String connectionId) {
        return findFullProfile(connectionId)
            .orElseThrow(() -> new ConfigurationException(
                "No connection profile found with id: '" + connectionId + "'"));
    }

    // ── Private ────────────────────────────────────────────────────────────────

    /**
     * Finds the full ConnectionProfile (with decrypted password) by ID.
     * Searches the profile manager's active loader.
     */
    private Optional<ConnectionProfile> findFullProfile(String connectionId) {
        // getActiveProfile(sessionId) returns the full profile when session-scoped
        // For direct lookup, activate the profile temporarily (no-op if already cached)
        try {
            // ConnectionProfileManager stores full profiles keyed by session;
            // for direct ID lookup we need the underlying loader
            return profileManager.listAllProfiles().stream()
                .filter(s -> s.id().equals(connectionId))
                .findFirst()
                .flatMap(summary -> {
                    // Re-activate to get the full profile
                    try {
                        ConnectionProfile p = profileManager.activateProfile(
                            "_resolver_internal_", connectionId);
                        return Optional.of(p);
                    } catch (Exception e) {
                        return Optional.empty();
                    }
                });
        } catch (Exception e) {
            log.warn("Error resolving profile '{}': {}", connectionId, e.getMessage());
            return Optional.empty();
        }
    }
}
