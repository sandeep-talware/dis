package com.dis.adapter.api;

import com.dis.common.model.ConnectionProfile;

/**
 * Abstract Factory interface — creates the correct {@link DatabaseAdapter}
 * implementation for a given {@link ConnectionProfile}.
 *
 * <p>Implementations are responsible for caching adapters per connection ID
 * to avoid re-creating HikariCP pools on every request.  An eviction method
 * must be provided for when a profile is deleted or its credentials change.
 *
 * <p>Usage:
 * <pre>{@code
 * DatabaseAdapter adapter = factory.create(activeProfile);
 * List<SchemaObject> objects = adapter.getObjects("PUBLIC");
 * }</pre>
 *
 * @since 1.0.0
 */
public interface DatabaseAdapterFactory {

    /**
     * Returns (or creates) a {@link DatabaseAdapter} for the given profile.
     *
     * <p>The first call for a profile ID creates a new adapter and caches it.
     * Subsequent calls for the same profile ID return the cached instance,
     * unless the profile's credentials have changed (detected by comparing
     * the encrypted password hash).
     *
     * @param profile the connection profile describing the target database
     * @return ready-to-use adapter backed by a HikariCP pool
     * @throws com.dis.common.exception.ConfigurationException if the database
     *         type is unsupported or the adapter cannot be initialised
     */
    DatabaseAdapter create(ConnectionProfile profile);

    /**
     * Removes a cached adapter and closes its underlying HikariCP pool.
     * Call this when a connection profile is deleted or updated.
     *
     * @param connectionId the {@link ConnectionProfile#id()} to evict
     */
    void evict(String connectionId);

    /**
     * Closes all cached adapters and their pools.
     * Called on application shutdown.
     */
    void closeAll();
}
