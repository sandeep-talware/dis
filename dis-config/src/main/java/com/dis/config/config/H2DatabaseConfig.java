package com.dis.config.config;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.flywaydb.core.Flyway;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;

import javax.sql.DataSource;
import java.util.Properties;

/**
 * Spring configuration for the H2 embedded database used to store
 * application metadata (query history, saved queries, connection registry,
 * migration jobs).
 *
 * <h2>Bean naming convention</h2>
 * All beans are annotated with {@link Primary} because the application also
 * creates target-database {@link DataSource}s at runtime via
 * {@code HikariPoolManager}.  Marking the H2 beans as primary ensures that
 * Spring Data JPA, Flyway, and {@code @Transactional} use the H2 datasource
 * by default rather than a target database pool.
 *
 * <h2>H2 settings</h2>
 * <ul>
 *   <li>File-based storage — persists across restarts ({@code ./data/dis-meta}).</li>
 *   <li>{@code AUTO_SERVER=TRUE} — allows external tools (DBeaver, H2 console)
 *       to connect while the app is running.</li>
 *   <li>{@code DB_CLOSE_ON_EXIT=FALSE} — prevents H2 from closing on JVM exit
 *       before Spring's shutdown hooks run.</li>
 * </ul>
 *
 * <h2>Flyway</h2>
 * Flyway migrations are loaded from {@code classpath:db/migration}.
 * The initial schema is defined in {@code V1__init_schema.sql}.
 *
 * @since 1.0.0
 */
@Configuration
@EnableTransactionManagement
@EnableJpaRepositories(
    basePackages = "com.dis",
    entityManagerFactoryRef = "h2EntityManagerFactory",
    transactionManagerRef   = "h2TransactionManager"
)
public class H2DatabaseConfig {

    private static final Logger log = LoggerFactory.getLogger(H2DatabaseConfig.class);

    // ── H2 JDBC settings (bound from application.yml spring.datasource.*) ──
    @Value("${spring.datasource.url:jdbc:h2:file:./data/dis-meta;AUTO_SERVER=TRUE;DB_CLOSE_ON_EXIT=FALSE}")
    private String h2Url;

    @Value("${spring.datasource.username:sa}")
    private String h2Username;

    @Value("${spring.datasource.password:}")
    private String h2Password;

    // ── JPA / Hibernate settings ────────────────────────────────────────────
    @Value("${spring.jpa.show-sql:false}")
    private boolean showSql;

    @Value("${spring.jpa.hibernate.ddl-auto:validate}")
    private String ddlAuto;

    // ── Flyway settings ─────────────────────────────────────────────────────
    @Value("${spring.flyway.locations:classpath:db/migration}")
    private String flywayLocations;

    @Value("${spring.flyway.baseline-on-migrate:true}")
    private boolean baselineOnMigrate;

    // ── Beans ───────────────────────────────────────────────────────────────

    /**
     * H2 HikariCP DataSource — primary datasource for app metadata.
     *
     * <p>Pool size is kept intentionally small (max 5) because H2 serialises
     * writes internally anyway and a large pool provides no throughput benefit.
     *
     * @return configured {@link HikariDataSource} for H2
     */
    @Bean
    @Primary
    public DataSource h2DataSource() {
        HikariConfig cfg = new HikariConfig();
        cfg.setJdbcUrl(h2Url);
        cfg.setUsername(h2Username);
        cfg.setPassword(h2Password);
        cfg.setDriverClassName("org.h2.Driver");
        cfg.setPoolName("DIS-H2-Pool");
        cfg.setMaximumPoolSize(5);
        cfg.setMinimumIdle(2);
        cfg.setConnectionTimeout(20_000);
        cfg.setIdleTimeout(300_000);
        cfg.setMaxLifetime(900_000);
        // H2-specific connection init
        cfg.setConnectionInitSql("SET TRACE_LEVEL_SYSTEM_OUT 0");

        log.info("H2 DataSource configured: {}", h2Url);
        return new HikariDataSource(cfg);
    }

    /**
     * Runs Flyway database migrations against the H2 datasource on startup.
     *
     * <p>Flyway is called explicitly here (rather than relying on Spring Boot
     * auto-configuration) to ensure it runs <em>after</em> the H2 datasource
     * is fully constructed and <em>before</em> the JPA EntityManagerFactory
     * attempts to validate the schema.
     *
     * @param dataSource the H2 datasource (injected by Spring)
     * @return the configured and migrated {@link Flyway} instance
     */
    @Bean(initMethod = "migrate")
    @Primary
    public Flyway flyway(DataSource dataSource) {
        log.info("Configuring Flyway — locations: {}, baseline-on-migrate: {}",
            flywayLocations, baselineOnMigrate);

        return Flyway.configure()
            .dataSource(dataSource)
            .locations(flywayLocations)
            .baselineOnMigrate(baselineOnMigrate)
            .baselineVersion("0")
            .validateOnMigrate(true)
            .outOfOrder(false)
            .load();
    }

    /**
     * JPA {@link LocalContainerEntityManagerFactoryBean} pointing at H2.
     *
     * <p>Scans {@code com.dis.common.model} for {@code @Entity} classes.
     * Uses Hibernate as the JPA provider.
     *
     * @param dataSource the H2 datasource
     * @return entity manager factory
     */
    @Bean
    @Primary
    public LocalContainerEntityManagerFactoryBean h2EntityManagerFactory(DataSource dataSource) {
        HibernateJpaVendorAdapter vendorAdapter = new HibernateJpaVendorAdapter();
        vendorAdapter.setShowSql(showSql);
        vendorAdapter.setGenerateDdl(false); // Flyway owns DDL

        LocalContainerEntityManagerFactoryBean emf = new LocalContainerEntityManagerFactoryBean();
        emf.setDataSource(dataSource);
        emf.setPackagesToScan("com.dis.common.model");
        emf.setJpaVendorAdapter(vendorAdapter);
        emf.setJpaProperties(hibernateProperties());
        emf.setPersistenceUnitName("dis-h2");
        return emf;
    }

    /**
     * JPA transaction manager wired to the H2 entity manager factory.
     *
     * @param emf the H2 entity manager factory
     * @return primary transaction manager
     */
    @Bean
    @Primary
    public PlatformTransactionManager h2TransactionManager(
        LocalContainerEntityManagerFactoryBean emf
    ) {
        JpaTransactionManager txm = new JpaTransactionManager();
        txm.setEntityManagerFactory(emf.getObject());
        return txm;
    }

    // ── Private Helpers ──────────────────────────────────────────────────────

    /**
     * Hibernate-specific JPA properties.
     * {@code ddl-auto=validate} means Hibernate checks the schema but does not
     * modify it — Flyway is the sole schema manager.
     */
    private Properties hibernateProperties() {
        Properties props = new Properties();
        props.setProperty("hibernate.dialect",           "org.hibernate.dialect.H2Dialect");
        props.setProperty("hibernate.hbm2ddl.auto",     ddlAuto);
        props.setProperty("hibernate.format_sql",        "true");
        props.setProperty("hibernate.use_sql_comments",  "true");
        // Batching for bulk inserts (query history)
        props.setProperty("hibernate.jdbc.batch_size",   "50");
        props.setProperty("hibernate.order_inserts",     "true");
        props.setProperty("hibernate.order_updates",     "true");
        // Timezone — store all timestamps as UTC
        props.setProperty("hibernate.jdbc.time_zone",    "UTC");
        return props;
    }
}
