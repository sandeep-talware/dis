package com.dis.ai.config;

import com.dis.config.model.AppConfig;
import dev.langchain4j.model.chat.ChatLanguageModel;
import dev.langchain4j.model.googleai.GoogleAiGeminiChatModel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;

import java.time.Duration;

/**
 * Spring configuration that wires the LangChain4j Gemini chat model bean.
 *
 * <h2>Model settings</h2>
 * <ul>
 *   <li><strong>Model:</strong> {@code gemini-1.5-flash} — Google's fast, free-tier model</li>
 *   <li><strong>Temperature:</strong> 0.1 — low for deterministic tool-routing</li>
 *   <li><strong>Max output tokens:</strong> 2048 — sufficient for JSON IR responses</li>
 *   <li><strong>Timeout:</strong> 10 seconds — per-request wall-clock limit</li>
 * </ul>
 *
 * <h2>API key security</h2>
 * <p>The Gemini API key is read exclusively from {@link AppConfig#geminiApiKey()},
 * which binds it from the {@code DIS_GEMINI_API_KEY} environment variable.
 * It is never logged, never stored in source code, and never included in
 * application properties committed to version control.
 *
 * <h2>Fallback</h2>
 * <p>If the API key is blank at startup, the bean is created with a no-op model
 * that returns a fixed "API key not configured" response.  This allows the
 * application to start in environments where the AI layer is not used (e.g.
 * integration tests that only test the DB adapter layer).
 *
 * @since 1.0.0
 */
@Configuration
public class GeminiConfig {

    private static final Logger log = LoggerFactory.getLogger(GeminiConfig.class);

    private static final String MODEL_NAME    = "gemini-1.5-flash";
    private static final double TEMPERATURE   = 0.1;
    private static final int    MAX_TOKENS    = 2048;
    private static final int    TIMEOUT_SECS  = 10;

    private final AppConfig appConfig;

    public GeminiConfig(AppConfig appConfig) {
        this.appConfig = appConfig;
    }

    /**
     * Creates the primary {@link ChatLanguageModel} bean backed by Gemini 1.5 Flash.
     *
     * <p>This bean is injected into {@link com.dis.ai.service.IntentDetectionService},
     * {@link com.dis.ai.service.QuerySuggestionService}, and
     * {@link com.dis.ai.service.AutoCompleteService}.
     *
     * @return configured Gemini chat model
     */
    @Bean
    @Primary
    public ChatLanguageModel geminiChatModel() {
        String apiKey = appConfig.geminiApiKey();

        if (apiKey == null || apiKey.isBlank() || "REPLACE_ME".equals(apiKey)) {
            log.warn(
                "Gemini API key is not configured (dis.gemini-api-key). " +
                "AI features will return an error response until a valid key is set. " +
                "Set the GEMINI_API_KEY environment variable to enable AI features."
            );
            return noOpModel("Gemini API key not configured. "
                + "Set GEMINI_API_KEY environment variable to enable AI features.");
        }

        log.info("Configuring Gemini chat model: model={}, temperature={}, maxTokens={}",
            MODEL_NAME, TEMPERATURE, MAX_TOKENS);

        return GoogleAiGeminiChatModel.builder()
            .apiKey(apiKey)
            .modelName(MODEL_NAME)
            .temperature(TEMPERATURE)
            .maxOutputTokens(MAX_TOKENS)
            .timeout(Duration.ofSeconds(TIMEOUT_SECS))
            .logRequestsAndResponses(false)    // never log — may contain sensitive data
            .build();
    }

    /**
     * Creates a suggestion-optimised chat model bean with slightly higher temperature
     * for more varied query suggestions.  Used exclusively by
     * {@link com.dis.ai.service.QuerySuggestionService}.
     *
     * @return suggestion chat model with temperature 0.7
     */
    @Bean("suggestionChatModel")
    public ChatLanguageModel suggestionChatModel() {
        String apiKey = appConfig.geminiApiKey();
        if (apiKey == null || apiKey.isBlank() || "REPLACE_ME".equals(apiKey)) {
            return noOpModel("Gemini API key not configured.");
        }
        return GoogleAiGeminiChatModel.builder()
            .apiKey(apiKey)
            .modelName(MODEL_NAME)
            .temperature(0.7)                  // higher temp for creative suggestions
            .maxOutputTokens(512)              // suggestions are short
            .timeout(Duration.ofSeconds(TIMEOUT_SECS))
            .logRequestsAndResponses(false)
            .build();
    }

    /**
     * Creates a no-op {@link ChatLanguageModel} that always returns a fixed message.
     * Used as a safe fallback when the API key is not configured.
     *
     * @param message the fixed response message
     * @return no-op model
     */
    private ChatLanguageModel noOpModel(String message) {
        return userMessage -> {
            throw new IllegalStateException(message);
        };
    }
}
