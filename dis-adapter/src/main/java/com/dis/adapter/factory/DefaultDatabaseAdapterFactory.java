package com.dis.adapter.factory;

import com.dis.adapter.api.DatabaseAdapter;
import com.dis.adapter.api.DatabaseAdapterFactory;
import com.dis.adapter.impl.mssql.MSSQLAdapter;
import com.dis.adapter.impl.oracle.OracleAdapter;
import com.dis.adapter.impl.postgresql.PostgreSQLAdapter;
import com.dis.common.exception.ConfigurationException;
import com.dis.common.model.ConnectionProfile;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Default implementation of {@link DatabaseAdapterFactory}.
 *
 * <h2>Caching strategy</h2>
 * <p>Adapters are cached per {@link ConnectionProfile#id()}.  Each adapter
 * wraps a HikariCP pool, so creating a new adapter is expensive.
 * The cache key is the profile ID; when the profile's encrypted password
 * changes (detected by hash comparison), the stale adapter is evicted and
 * a fresh one is created.
 *
 * <h2>Eviction</h2>
 * <ul>
 *   <li>Explicit: call {@link #evict(String)} when a profile is deleted or updated.</li>
 *   <li>On shutdown: {@link #closeAll()} is called by Spring via {@code @PreDestroy}.</li>
 * </ul>
 *
 * <h2>Thread safety</h2>
 * Uses {@link ConcurrentHashMap#computeIfAbsent} for lock-free creation on first
 * access and {@code synchronized} eviction to prevent race conditions during teardown.
 *
 * @since 1.0.0
 */
@Component
public class DefaultDatabaseAdapterFactory implements DatabaseAdapterFactory {

    private static final Logger log = LoggerFactory.getLogger(DefaultDatabaseAdapterFactory.class);

    /** Query timeout applied to all adapters created by this factory. */
    @Value("${dis.query-timeout-seconds:120}")
    private int queryTimeoutSeconds;

    /**
     * Primary adapter cache: profileId → adapter instance.
     * The adapter holds a HikariCP pool; entries are long-lived.
     */
    private final ConcurrentHashMap<String, DatabaseAdapter> adapterCache =
        new ConcurrentHashMap<>();

    /**
     * Password-hash cache for stale-entry detection.
     * Maps profileId → System.identityHashCode(encryptedPassword).
     */
    private final ConcurrentHashMap<String, Integer> passwordHashCache =
        new ConcurrentHashMap<>();

    // ── DatabaseAdapterFactory Implementation ─────────────────────────────────

    /**
     * {@inheritDoc}
     *
     * <p>Creates and caches an adapter on first access for a given profile ID.
     * If the profile's password has changed since the adapter was cached, the
     * old adapter is evicted and a new one is created.
     */
    @Override
    public DatabaseAdapter create(ConnectionProfile profile) {
        Objects.requireNonNull(profile, "ConnectionProfile must not be null");

        int currentPasswordHash = profile.encryptedPassword().hashCode();

        // Check for stale cached adapter (password rotation)
        Integer cachedHash = passwordHashCache.get(profile.id());
        if (cachedHash != null && !cachedHash.equals(currentPasswordHash)) {
            log.info("Password change detected for profile '{}' — evicting stale adapter.", profile.id());
            evict(profile.id());
        }

        return adapterCache.computeIfAbsent(profile.id(), id -> {
            log.info("Creating {} adapter for profile: '{}'", profile.type(), profile.id());
            DatabaseAdapter adapter = createAdapter(profile);
            passwordHashCache.put(id, currentPasswordHash);
            return adapter;
        });
    }

    /**
     * {@inheritDoc}
     *
     * <p>Closes the adapter's HikariCP pool before removing it from the cache.
     */
    @Override
    public synchronized void evict(String connectionId) {
        DatabaseAdapter adapter = adapterCache.remove(connectionId);
        passwordHashCache.remove(connectionId);
        if (adapter != null) {
            try {
                adapter.close();
                log.info("Evicted adapter for profile: '{}'", connectionId);
            } catch (Exception e) {
                log.warn("Error closing evicted adapter '{}': {}", connectionId, e.getMessage());
            }
        }
    }

    /**
     * {@inheritDoc}
     * Called automatically on Spring application shutdown.
     */
    @Override
    @PreDestroy
    public synchronized void closeAll() {
        log.info("Closing all {} cached database adapters...", adapterCache.size());
        adapterCache.forEach((id, adapter) -> {
            try {
                adapter.close();
                log.debug("Closed adapter for: '{}'", id);
            } catch (Exception e) {
                log.warn("Error closing adapter '{}': {}", id, e.getMessage());
            }
        });
        adapterCache.clear();
        passwordHashCache.clear();
        log.info("All adapters closed.");
    }

    /**
     * Returns a read-only view of the currently cached adapter IDs.
     * Useful for monitoring and health-check endpoints.
     *
     * @return unmodifiable set of cached profile IDs
     */
    public java.util.Set<String> getCachedProfileIds() {
        return Map.copyOf(adapterCache).keySet();
    }

    /**
     * Returns the number of currently active adapter instances.
     *
     * @return adapter cache size
     */
    public int getCacheSize() { return adapterCache.size(); }

    // ── Private — Adapter Creation ────────────────────────────────────────────

    /**
     * Creates a new adapter instance for the given profile using a switch
     * expression over {@link com.dis.common.enums.DatabaseType}.
     *
     * <p>Adding support for a new database requires only a new case here
     * and a new adapter implementation — no changes to the interface or
     * callers (Open/Closed Principle).
     */
    private DatabaseAdapter createAdapter(ConnectionProfile profile) {
        return switch (profile.type()) {
            case ORACLE     -> new OracleAdapter(profile, queryTimeoutSeconds);
            case POSTGRESQL -> new PostgreSQLAdapter(profile, queryTimeoutSeconds);
            case MSSQL      -> new MSSQLAdapter(profile, queryTimeoutSeconds);
        };
    }
}
