package com.dis.ai.model;

import java.time.Instant;
import java.util.Objects;

/**
 * Immutable record representing a single turn in a conversation with the AI.
 *
 * <p>Used by {@link com.dis.ai.service.ConversationService} to maintain
 * per-session history that is injected into Gemini prompts for context.
 *
 * @param role      Message role: {@code "user"}, {@code "assistant"}, or {@code "system"}.
 * @param content   Message text content.
 * @param timestamp When this message was created.
 *
 * @since 1.0.0
 */
public record ConversationMessage(String role, String content, Instant timestamp) {

    /** Permitted role values. */
    public static final String ROLE_USER      = "user";
    public static final String ROLE_ASSISTANT = "assistant";
    public static final String ROLE_SYSTEM    = "system";

    /** Compact constructor — validates role and content. */
    public ConversationMessage {
        Objects.requireNonNull(role,    "role must not be null");
        Objects.requireNonNull(content, "content must not be null");
        if (!role.equals(ROLE_USER) && !role.equals(ROLE_ASSISTANT) && !role.equals(ROLE_SYSTEM)) {
            throw new IllegalArgumentException("Invalid role: '" + role
                + "'. Must be user, assistant, or system.");
        }
        timestamp = Objects.requireNonNullElseGet(timestamp, Instant::now);
    }

    /** Creates a user message with the current timestamp. */
    public static ConversationMessage user(String content) {
        return new ConversationMessage(ROLE_USER, content, Instant.now());
    }

    /** Creates an assistant message with the current timestamp. */
    public static ConversationMessage assistant(String content) {
        return new ConversationMessage(ROLE_ASSISTANT, content, Instant.now());
    }

    /** Creates a system message with the current timestamp. */
    public static ConversationMessage system(String content) {
        return new ConversationMessage(ROLE_SYSTEM, content, Instant.now());
    }

    /**
     * Formats this message for insertion into a prompt template.
     * Example: {@code "[USER]: show me all orders"}
     *
     * @return formatted string
     */
    public String toPromptLine() {
        return "[" + role.toUpperCase() + "]: " + content;
    }
}
