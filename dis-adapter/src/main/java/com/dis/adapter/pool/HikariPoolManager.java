package com.dis.adapter.pool;
import com.dis.common.model.ConnectionProfile;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
/**
 * Manages a HikariCP pool per ConnectionProfile id.
 * Pools are created on first access and cached for reuse.
 */
@Slf4j
@Component
public class HikariPoolManager {
    private final Map<String, HikariDataSource> pools = new ConcurrentHashMap<>();
    public HikariDataSource getOrCreate(ConnectionProfile profile, String jdbcUrl, String driverClass) {
        return pools.computeIfAbsent(profile.id(), id -> {
            log.info("Creating HikariCP pool for: {}", profile.id());
            HikariConfig cfg = new HikariConfig();
            cfg.setJdbcUrl(jdbcUrl);
            cfg.setUsername(profile.username());
            cfg.setPassword(profile.password());
            cfg.setDriverClassName(driverClass);
            cfg.setPoolName("DIS-" + profile.id());
            cfg.setMaximumPoolSize(10);
            cfg.setMinimumIdle(2);
            cfg.setConnectionTimeout(30_000);
            cfg.setIdleTimeout(600_000);
            cfg.setMaxLifetime(1_800_000);
            return new HikariDataSource(cfg);
        });
    }
    public void evict(String profileId) {
        HikariDataSource ds = pools.remove(profileId);
        if (ds != null && !ds.isClosed()) { ds.close(); log.info("Closed pool: {}", profileId); }
    }
    public void closeAll() { pools.values().forEach(ds -> { if (!ds.isClosed()) ds.close(); }); pools.clear(); }
}
