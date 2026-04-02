package com.dis.ai.engine;
import com.dis.ai.gemini.GeminiChatService;
import com.dis.common.exceptions.AiException;
import com.dis.common.model.IntentResult;
import com.dis.common.utils.JsonUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import java.util.Map;
/**
 * Gemini 1.5 Flash intent engine.
 * Sends a structured prompt and parses the JSON IR response.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class GeminiIntentEngine implements IntentEngine {
    private final GeminiChatService chatService;
    private static final String SYSTEM_PROMPT =
        "You are a database assistant. Respond ONLY with a JSON object: " +
        "{toolName: string, parameters: object, confidence: number}. " +
        "Available tools: execute_query, schema_browser, explain_plan, test_connection. " +
        "Database context: %s";
    @Override
    public IntentResult parse(String userInput, String ctx) {
        String raw;
        try { raw = chatService.chat(SYSTEM_PROMPT.formatted(ctx), userInput); }
        catch (Exception e) { throw new AiException("Gemini call failed", e); }
        log.debug("Gemini raw response: {}", raw);
        try {
            String clean = raw.replaceAll("(?s)```json\\s*", "").replaceAll("(?s)```\\s*", "").trim();
            Map<?,?> map = JsonUtils.fromJson(clean, Map.class);
            return new IntentResult(
                (String) map.get("toolName"),
                map.get("parameters"),
                ((Number) map.getOrDefault("confidence", 0.8)).doubleValue(),
                raw
            );
        } catch (Exception e) { throw new AiException("Failed to parse Gemini JSON: " + raw, e); }
    }
}
