package com.dis.app;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.scheduling.annotation.EnableAsync;

/**
 * Database Intelligence System — Spring Boot entry point.
 *
 * <p>Component-scans all {@code com.dis.*} packages, which are contributed
 * by the individual Maven modules on the classpath.
 *
 * <p>Start with dev profile:
 * <pre>
 *   java -jar dis-app.jar --spring.profiles.active=dev
 * </pre>
 */
@SpringBootApplication(scanBasePackages = "com.dis")
@ConfigurationPropertiesScan("com.dis")
@EnableAsync
public class DatabaseIntelligenceApplication {

    public static void main(String[] args) {
        SpringApplication.run(DatabaseIntelligenceApplication.class, args);
    }
}
