package com.dis.config.config;

import com.dis.config.loader.ConnectionProfileLoader;
import com.dis.config.loader.YamlConnectionParser;
import com.dis.config.manager.ConnectionProfileManager;
import com.dis.config.model.AppConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Spring auto-configuration for the {@code dis-config} module.
 *
 * <p>Wires the following beans in dependency order:
 * <ol>
 *   <li>{@link AppConfig} — bound from {@code application.yml} via
 *       {@link EnableConfigurationProperties}</li>
 *   <li>{@link YamlConnectionParser} — stateless YAML-to-record converter</li>
 *   <li>{@link ConnectionProfileLoader} — directory scanner + hot-reload watcher</li>
 *   <li>{@link ConnectionProfileManager} — session-scoped service facade</li>
 * </ol>
 *
 * <p>All beans are singletons.  The manager uses {@code ConcurrentHashMap}
 * internally so it is safe for concurrent access from multiple request threads.
 *
 * <p>This class is designed to be imported by the {@code dis-app} module's
 * main {@code @SpringBootApplication} class via component scanning of the
 * {@code com.dis} package root.  No explicit {@code @Import} is needed.
 *
 * @since 1.0.0
 */
@Configuration
@EnableConfigurationProperties(AppConfig.class)
public class DisConfigAutoConfiguration {

    private static final Logger log = LoggerFactory.getLogger(DisConfigAutoConfiguration.class);

    /**
     * Creates the stateless YAML parser bean.
     *
     * @return singleton {@link YamlConnectionParser}
     */
    @Bean
    public YamlConnectionParser yamlConnectionParser() {
        log.debug("Registering YamlConnectionParser bean");
        return new YamlConnectionParser();
    }

    /**
     * Creates the profile loader, wired with the parser and all settings
     * from {@link AppConfig}.
     *
     * <p>The loader calls {@code @PostConstruct} to perform the initial
     * directory scan after Spring injects all its dependencies.
     *
     * @param parser    the YAML parser bean
     * @param appConfig bound application configuration
     * @return singleton {@link ConnectionProfileLoader}
     */
    @Bean
    public ConnectionProfileLoader connectionProfileLoader(
        YamlConnectionParser parser,
        AppConfig appConfig
    ) {
        log.info("Registering ConnectionProfileLoader — profiles dir: '{}', hot-reload: {}",
            appConfig.connectionProfilesDir(), appConfig.hotReloadEnabled());

        return new ConnectionProfileLoader(
            parser,
            appConfig.connectionProfilesDir(),
            appConfig.isEncryptionEnabled() ? appConfig.encryptionSecret() : null,
            appConfig.hotReloadEnabled()
        );
    }

    /**
     * Creates the connection profile manager service.
     *
     * @param loader    the profile loader bean
     * @param appConfig bound application configuration
     * @return singleton {@link ConnectionProfileManager}
     */
    @Bean
    public ConnectionProfileManager connectionProfileManager(
        ConnectionProfileLoader loader,
        AppConfig appConfig
    ) {
        log.debug("Registering ConnectionProfileManager bean");
        return new ConnectionProfileManager(loader, appConfig);
    }
}
