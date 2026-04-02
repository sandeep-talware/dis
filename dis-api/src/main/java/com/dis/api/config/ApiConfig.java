package com.dis.api.config;

import com.dis.config.model.AppConfig;
import io.swagger.v3.oas.models.*;
import io.swagger.v3.oas.models.info.*;
import io.swagger.v3.oas.models.servers.Server;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.*;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.web.servlet.config.annotation.*;

import java.util.concurrent.Executor;

// ═══════════════════════════════════════════════════════════════════════════════
// WebMvcConfig
// ═══════════════════════════════════════════════════════════════════════════════

/**
 * Spring MVC configuration — CORS rules and request logging interceptor.
 *
 * <h2>CORS policy</h2>
 * <ul>
 *   <li>{@code http://localhost:3000} — React dev server</li>
 *   <li>{@code http://localhost:8080} — same-origin production requests</li>
 * </ul>
 *
 * <p>In production, {@code allowedOriginPatterns} should be restricted to
 * the actual deployment domain.
 *
 * @since 1.0.0
 */
@Configuration
class WebMvcConfig implements WebMvcConfigurer {

    private static final Logger log = LoggerFactory.getLogger(WebMvcConfig.class);

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping("/api/**")
            .allowedOriginPatterns(
                "http://localhost:3000",   // React dev server (npm start)
                "http://localhost:8080",   // Same-origin production
                "http://127.0.0.1:3000",
                "http://127.0.0.1:8080"
            )
            .allowedMethods("GET", "POST", "PUT", "DELETE", "PATCH", "OPTIONS")
            .allowedHeaders("*")
            .allowCredentials(true)
            .maxAge(3600);
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new org.springframework.web.servlet.HandlerInterceptor() {
            @Override
            public boolean preHandle(
                jakarta.servlet.http.HttpServletRequest req,
                jakarta.servlet.http.HttpServletResponse res,
                Object handler
            ) {
                log.debug("[{}] {} {}", req.getMethod(), req.getRequestURI(),
                    req.getQueryString() != null ? "?" + req.getQueryString() : "");
                return true;
            }
        });
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// OpenApiConfig
// ═══════════════════════════════════════════════════════════════════════════════

/**
 * SpringDoc OpenAPI 2.x configuration.
 *
 * <p>Produces the OpenAPI spec at {@code /api-docs} and serves Swagger UI
 * at {@code /swagger-ui.html}.
 *
 * @since 1.0.0
 */
@Configuration
class OpenApiConfig {

    @Bean
    OpenAPI disOpenApi() {
        return new OpenAPI()
            .info(new Info()
                .title("Database Intelligence System API")
                .description("""
                    AI-powered, database-agnostic intelligence platform.

                    - Natural language → SQL via Google Gemini 1.5 Flash
                    - Supports Oracle, PostgreSQL, MSSQL
                    - Cross-database migration with schema translation
                    - MCP-style pluggable tool framework
                    """)
                .version("1.0.0")
                .contact(new Contact()
                    .name("DIS Platform")
                    .url("https://github.com/your-org/dis"))
                .license(new License().name("MIT")))
            .addServersItem(new Server()
                .url("http://localhost:8080")
                .description("Local development"))
            .addServersItem(new Server()
                .url("/")
                .description("Current server"));
    }
}

// ═══════════════════════════════════════════════════════════════════════════════
// AsyncConfig
// ═══════════════════════════════════════════════════════════════════════════════

/**
 * Configures the Spring thread pool used for async migration jobs.
 *
 * <p>Migration jobs are long-running and must not block HTTP request threads.
 * This executor is injected into {@link com.dis.migration.service.MigrationService}
 * for job submission.
 *
 * <h2>Pool sizing</h2>
 * <ul>
 *   <li>Core pool: 2 threads (always available)</li>
 *   <li>Max pool: 5 threads (burst capacity for concurrent migrations)</li>
 *   <li>Queue capacity: 10 pending jobs</li>
 * </ul>
 *
 * @since 1.0.0
 */
@Configuration
@org.springframework.scheduling.annotation.EnableAsync
@org.springframework.scheduling.annotation.EnableScheduling
class AsyncConfig {

    /**
     * Thread pool for asynchronous migration jobs.
     * Bean name {@code "migrationTaskExecutor"} is used by
     * {@code @Async("migrationTaskExecutor")} annotations.
     */
    @Bean("migrationTaskExecutor")
    ThreadPoolTaskExecutor migrationTaskExecutor() {
        ThreadPoolTaskExecutor exec = new ThreadPoolTaskExecutor();
        exec.setCorePoolSize(2);
        exec.setMaxPoolSize(5);
        exec.setQueueCapacity(10);
        exec.setThreadNamePrefix("dis-migration-");
        exec.setWaitForTasksToCompleteOnShutdown(true);
        exec.setAwaitTerminationSeconds(60);
        exec.initialize();
        return exec;
    }

    /**
     * General-purpose async executor for non-migration background tasks
     * (e.g. suggestion generation, query history cleanup).
     */
    @Bean("generalTaskExecutor")
    Executor generalTaskExecutor() {
        ThreadPoolTaskExecutor exec = new ThreadPoolTaskExecutor();
        exec.setCorePoolSize(4);
        exec.setMaxPoolSize(8);
        exec.setQueueCapacity(50);
        exec.setThreadNamePrefix("dis-async-");
        exec.initialize();
        return exec;
    }
}
