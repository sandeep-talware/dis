package com.dis.ai.gemini;
import com.dis.common.exceptions.AiException;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.ChatLanguageModel;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
/**
 * LangChain4j-backed GeminiChatService.
 * ChatLanguageModel bean auto-configured from langchain4j.google-ai-gemini.* in application.yml.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class LangChain4jGeminiChatService implements GeminiChatService {
    private final ChatLanguageModel chatModel;
    @Override
    public String chat(String systemPrompt, String userMessage) {
        try {
            var response = chatModel.generate(SystemMessage.from(systemPrompt), UserMessage.from(userMessage));
            return response.content().text();
        } catch (Exception e) { throw new AiException("Gemini API call failed: " + e.getMessage(), e); }
    }
}
