package com.dis.config.model;

import jakarta.validation.constraints.*;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Strongly-typed binding for all DIS application configuration properties.
 *
 * <p>Bound from the {@code dis} prefix in {@code application.yml} (or
 * environment variables using Spring's relaxed binding rules).
 *
 * <h2>Minimal application.yml example</h2>
 * <pre>{@code
 * dis:
 *   gemini-api-key: ${GEMINI_API_KEY}
 *   connection-profiles-dir: ./connections
 *   encryption-secret: ${DIS_APP_SECRET}
 *   max-pool-size: 10
 *   query-timeout-seconds: 120
 *   hot-reload-enabled: true
 *   ai:
 *     model-name: gemini-1.5-flash
 *     temperature: 0.2
 *     max-output-tokens: 2048
 *   history:
 *     retention-days: 90
 *     max-rows-default: 1000
 *     max-rows-hard-limit: 50000
 * }</pre>
 *
 * <p>This class uses records for each nested configuration group.
 * Records are immutable once bound by Spring, giving thread-safe
 * access to all configuration values.
 *
 * @since 1.0.0
 */
@ConfigurationProperties(prefix = "dis")
@Validated
public record AppConfig(

    // ── AI / Gemini ─────────────────────────────────────────────────────────

    /**
     * Google AI Studio API key for Gemini.
     * Set via {@code GEMINI_API_KEY} environment variable.
     * Never commit to source control.
     */
    @NotBlank(message = "dis.gemini-api-key must not be blank — set GEMINI_API_KEY env var")
    String geminiApiKey,

    // ── Connection Profiles ──────────────────────────────────────────────────

    /**
     * Path to the directory containing {@code *.yml} connection profile files.
     * May be relative (resolved from the working directory) or absolute.
     */
    @NotBlank(message = "dis.connection-profiles-dir must not be blank")
    String connectionProfilesDir,

    /**
     * Application-level secret used for AES-256-GCM password encryption.
     * Set via {@code DIS_APP_SECRET} environment variable.
     * If blank, password decryption is disabled (dev mode — plaintext passwords
     * in YAML are accepted with a warning).
     */
    String encryptionSecret,   // nullable in dev mode

    // ── Connection Pool ──────────────────────────────────────────────────────

    /**
     * Maximum HikariCP pool size per connection profile.
     * Defaults to 10.
     */
    @Min(value = 1,  message = "dis.max-pool-size must be >= 1")
    @Max(value = 200, message = "dis.max-pool-size must be <= 200")
    int maxPoolSize,

    // ── Query Execution ──────────────────────────────────────────────────────

    /**
     * Maximum seconds allowed for a single query to execute before the
     * JDBC statement is cancelled.  Defaults to 120.
     */
    @Min(value = 1,    message = "dis.query-timeout-seconds must be >= 1")
    @Max(value = 3600, message = "dis.query-timeout-seconds must be <= 3600")
    int queryTimeoutSeconds,

    // ── Hot Reload ───────────────────────────────────────────────────────────

    /**
     * Whether to enable the WatchService-based hot reload of profile files.
     * Set to {@code false} in production to avoid unexpected profile changes.
     */
    boolean hotReloadEnabled,

    // ── Nested groups ────────────────────────────────────────────────────────

    /** AI model configuration. */
    @NotNull AiConfig ai,

    /** Query history and result limits. */
    @NotNull HistoryConfig history

) {

    // ── Default constructor for Spring — provides defaults for optional fields ──

    /**
     * Compact constructor that applies default values for optional numeric fields
     * when Spring binds a partial YAML (e.g. minimal dev config).
     */
    public AppConfig {
        // Apply defaults for primitives that Spring may leave at 0
        if (maxPoolSize <= 0)         maxPoolSize         = 10;
        if (queryTimeoutSeconds <= 0) queryTimeoutSeconds = 120;
        if (ai      == null) ai      = AiConfig.defaults();
        if (history == null) history = HistoryConfig.defaults();
    }

    // ── Nested Records ───────────────────────────────────────────────────────

    /**
     * Configuration for the AI / LangChain4j / Gemini layer.
     *
     * @param modelName       Gemini model identifier (e.g. {@code "gemini-1.5-flash"}).
     * @param temperature     Sampling temperature [0.0, 1.0].  Lower = more deterministic.
     * @param maxOutputTokens Maximum tokens in the model's response.
     * @param maxRetries      Number of retry attempts on transient API errors.
     * @param confidenceThreshold Minimum intent confidence score [0.0, 1.0] required
     *                            before routing to a tool.  Below this, the engine
     *                            returns a clarification prompt.
     */
    public record AiConfig(
        @NotBlank String modelName,

        @DecimalMin("0.0") @DecimalMax("1.0")
        double temperature,

        @Min(256) @Max(8192)
        int maxOutputTokens,

        @Min(0) @Max(5)
        int maxRetries,

        @DecimalMin("0.0") @DecimalMax("1.0")
        double confidenceThreshold
    ) {
        /** Returns sensible defaults when the {@code dis.ai} block is omitted. */
        public static AiConfig defaults() {
            return new AiConfig("gemini-1.5-flash", 0.2, 2048, 3, 0.7);
        }
    }

    /**
     * Query history storage and result-limit configuration.
     *
     * @param retentionDays     How many days to keep query history entries in H2.
     *                          Entries older than this are purged on startup.
     * @param maxRowsDefault    Default row limit applied when the user does not
     *                          specify one.
     * @param maxRowsHardLimit  Absolute maximum rows that any query may return,
     *                          regardless of user request.  Prevents OOM on
     *                          runaway queries.
     */
    public record HistoryConfig(

        @Min(1) @Max(3650)
        int retentionDays,

        @Min(1) @Max(100_000)
        int maxRowsDefault,

        @Min(1) @Max(1_000_000)
        int maxRowsHardLimit

    ) {
        /** Returns sensible defaults when the {@code dis.history} block is omitted. */
        public static HistoryConfig defaults() {
            return new HistoryConfig(90, 1000, 50_000);
        }
    }

    // ── Convenience ─────────────────────────────────────────────────────────

    /**
     * Returns {@code true} if password encryption is enabled (i.e.
     * {@code encryptionSecret} is configured).
     *
     * @return {@code true} when encryption is active
     */
    public boolean isEncryptionEnabled() {
        return encryptionSecret != null && !encryptionSecret.isBlank();
    }
}
