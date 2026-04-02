package com.dis.ai.engine;
import com.dis.common.model.IntentResult;
/**
 * Converts free-text input into a structured IntentResult (JSON IR)
 * via Gemini 1.5 Flash.
 */
public interface IntentEngine {
    IntentResult parse(String userInput, String activeConnectionContext);
}
