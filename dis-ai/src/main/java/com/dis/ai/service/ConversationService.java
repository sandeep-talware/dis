package com.dis.ai.service;

import com.dis.ai.model.ConversationMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * Manages per-session conversation history used to provide context to Gemini.
 *
 * <h2>Session model</h2>
 * <p>Each session is identified by a string ID (typically a UUID from the React
 * frontend).  History is stored entirely in memory and survives only while the
 * application is running.
 *
 * <h2>Sliding window</h2>
 * <p>History is capped at {@value #MAX_HISTORY_SIZE} messages per session using
 * a sliding window — when the cap is reached, the oldest message is removed.
 * System messages are never evicted.
 *
 * <h2>TTL-based cleanup</h2>
 * <p>Sessions that have received no new messages for {@value #SESSION_TTL_HOURS}
 * hours are automatically evicted by a scheduled task.
 *
 * @since 1.0.0
 */
@Service
public class ConversationService {

    private static final Logger log = LoggerFactory.getLogger(ConversationService.class);

    /** Maximum messages kept per session (sliding window). */
    static final int MAX_HISTORY_SIZE = 20;

    /** Hours of inactivity before a session is auto-expired. */
    static final int SESSION_TTL_HOURS = 4;

    /**
     * Inner record tracking a session's history and last-activity timestamp.
     */
    private record Session(
        List<ConversationMessage> messages,
        Instant lastActivity
    ) {}

    /** Session ID → session data. */
    private final ConcurrentHashMap<String, Session> sessions = new ConcurrentHashMap<>();

    // ── Public API ────────────────────────────────────────────────────────────

    /**
     * Appends a message to the session history.
     *
     * <p>If the session exceeds {@value #MAX_HISTORY_SIZE} messages, the oldest
     * non-system message is removed to maintain the sliding window.
     *
     * @param sessionId unique session identifier
     * @param message   message to append
     */
    public void addMessage(String sessionId, ConversationMessage message) {
        requireNonBlank(sessionId, "sessionId");
        Objects.requireNonNull(message, "message must not be null");

        sessions.compute(sessionId, (id, existing) -> {
            List<ConversationMessage> history = existing == null
                ? new ArrayList<>()
                : new ArrayList<>(existing.messages());

            history.add(message);

            // Enforce sliding window — remove oldest non-system message
            if (history.size() > MAX_HISTORY_SIZE) {
                for (int i = 0; i < history.size(); i++) {
                    if (!ConversationMessage.ROLE_SYSTEM.equals(history.get(i).role())) {
                        history.remove(i);
                        break;
                    }
                }
            }
            return new Session(Collections.unmodifiableList(history), Instant.now());
        });
    }

    /**
     * Returns the full conversation history for a session.
     *
     * @param sessionId unique session identifier
     * @return unmodifiable list of messages; empty if session not found
     */
    public List<ConversationMessage> getHistory(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) return Collections.emptyList();
        Session session = sessions.get(sessionId);
        return session != null ? session.messages() : Collections.emptyList();
    }

    /**
     * Returns the conversation history formatted for prompt injection.
     *
     * <p>Each message is formatted as {@code [ROLE]: content}, joined by newlines.
     * Returns {@code "(no history)"} when the session has no prior messages.
     *
     * @param sessionId unique session identifier
     * @return formatted history string
     */
    public String getFormattedHistory(String sessionId) {
        List<ConversationMessage> history = getHistory(sessionId);
        if (history.isEmpty()) return "(no history)";
        return history.stream()
            .map(ConversationMessage::toPromptLine)
            .collect(Collectors.joining("\n"));
    }

    /**
     * Removes all messages for a session (e.g. on logout or explicit reset).
     *
     * @param sessionId unique session identifier
     */
    public void clearSession(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) return;
        sessions.remove(sessionId);
        log.debug("Cleared conversation for session: {}", sessionId);
    }

    /**
     * Returns the number of messages in a session.
     *
     * @param sessionId unique session identifier
     * @return message count; 0 if session not found
     */
    public int getMessageCount(String sessionId) {
        Session session = sessions.get(sessionId);
        return session != null ? session.messages().size() : 0;
    }

    /**
     * Returns a one-sentence summary of the most recent exchange in the session.
     * Useful for logging and debugging.
     *
     * @param sessionId unique session identifier
     * @return summary string
     */
    public String getSummary(String sessionId) {
        List<ConversationMessage> history = getHistory(sessionId);
        if (history.isEmpty()) return "No conversation history for session: " + sessionId;
        ConversationMessage last = history.get(history.size() - 1);
        return String.format("Session '%s': %d message(s), last from [%s] at %s",
            sessionId, history.size(), last.role(), last.timestamp());
    }

    /**
     * Returns the number of active sessions.
     *
     * @return active session count
     */
    public int getActiveSessionCount() { return sessions.size(); }

    // ── TTL Cleanup ────────────────────────────────────────────────────────────

    /**
     * Evicts sessions that have been inactive for longer than {@value #SESSION_TTL_HOURS} hours.
     * Runs every 30 minutes.
     */
    @Scheduled(fixedDelay = 30 * 60 * 1000L)
    public void evictExpiredSessions() {
        Instant cutoff = Instant.now().minus(SESSION_TTL_HOURS, ChronoUnit.HOURS);
        int before = sessions.size();
        sessions.entrySet().removeIf(e -> e.getValue().lastActivity().isBefore(cutoff));
        int evicted = before - sessions.size();
        if (evicted > 0) {
            log.info("Evicted {} expired conversation session(s).", evicted);
        }
    }

    // ── Private ────────────────────────────────────────────────────────────────

    private static void requireNonBlank(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("'" + field + "' must not be blank");
        }
    }
}
