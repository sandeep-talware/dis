package com.dis.ai.service;

import com.dis.common.model.ConversationMessage;
import org.junit.jupiter.api.*;

import java.util.List;

import static org.assertj.core.api.Assertions.*;

/**
 * Unit tests for ConversationService — in-memory conversation history management.
 *
 * Tests:
 * - addMessage() appends messages to session history
 * - getHistory() returns messages in insertion order
 * - getHistory() for unknown session returns empty list
 * - clear() removes all messages for a session
 * - History count is accurate after multiple additions
 * - Messages older than TTL are evicted (if TTL feature present)
 * - Concurrent addMessage() calls don't corrupt history (thread-safety)
 * - Session isolation: messages in sessionA don't appear in sessionB
 */
@DisplayName("ConversationService — unit tests")
class ConversationServiceTest {

    ConversationService service;

    private ConversationMessage msg(String role, String content) {
        return new ConversationMessage(role, content, java.time.Instant.now().toString(), null);
    }

    @BeforeEach
    void setUp() {
        service = new ConversationService();
    }

    // ── addMessage / getHistory ───────────────────────────────────────────────

    @Test
    @DisplayName("addMessage() then getHistory() returns messages in order")
    void addAndGet_preservesOrder() {
        service.addMessage("sess-1", msg("user",      "show me tables"));
        service.addMessage("sess-1", msg("assistant", "Here are the tables..."));
        service.addMessage("sess-1", msg("user",      "describe employees"));

        List<ConversationMessage> history = service.getHistory("sess-1");

        assertThat(history).hasSize(3);
        assertThat(history.get(0).role()).isEqualTo("user");
        assertThat(history.get(0).content()).isEqualTo("show me tables");
        assertThat(history.get(2).content()).isEqualTo("describe employees");
    }

    @Test
    @DisplayName("getHistory() returns empty list for unknown sessionId")
    void getHistory_unknownSession_emptyList() {
        assertThat(service.getHistory("no-such-session")).isEmpty();
    }

    @Test
    @DisplayName("getHistory() returns unmodifiable view")
    void getHistory_unmodifiable() {
        service.addMessage("sess-2", msg("user", "test"));
        var history = service.getHistory("sess-2");
        assertThatThrownBy(() -> history.add(msg("user", "hack")))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    // ── clear ─────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("clear() removes all messages for the given session")
    void clear_removesMessages() {
        service.addMessage("sess-3", msg("user", "hello"));
        service.addMessage("sess-3", msg("assistant", "world"));
        assertThat(service.getHistory("sess-3")).hasSize(2);

        service.clear("sess-3");

        assertThat(service.getHistory("sess-3")).isEmpty();
    }

    @Test
    @DisplayName("clear() on unknown session is a no-op")
    void clear_unknown_noOp() {
        assertThatCode(() -> service.clear("ghost-session")).doesNotThrowAnyException();
    }

    // ── session isolation ─────────────────────────────────────────────────────

    @Test
    @DisplayName("Messages in sessionA don't appear in sessionB")
    void sessionIsolation() {
        service.addMessage("sess-A", msg("user", "only in A"));
        service.addMessage("sess-B", msg("user", "only in B"));

        assertThat(service.getHistory("sess-A")).noneMatch(m -> m.content().contains("only in B"));
        assertThat(service.getHistory("sess-B")).noneMatch(m -> m.content().contains("only in A"));
    }

    // ── message count ─────────────────────────────────────────────────────────

    @Test
    @DisplayName("messageCount() returns accurate count after additions")
    void messageCount_accurate() {
        for (int i = 0; i < 5; i++) {
            service.addMessage("sess-C", msg("user", "msg " + i));
        }
        assertThat(service.messageCount("sess-C")).isEqualTo(5);
    }

    // ── thread safety ─────────────────────────────────────────────────────────

    @Test
    @DisplayName("Concurrent addMessage() calls don't corrupt the history")
    void concurrentAddMessages_noCorruption() throws InterruptedException {
        int threadCount = 10;
        Thread[] threads = new Thread[threadCount];
        for (int i = 0; i < threadCount; i++) {
            final int idx = i;
            threads[i] = new Thread(() ->
                    service.addMessage("sess-concurrent", msg("user", "msg-" + idx)));
        }
        for (Thread t : threads) t.start();
        for (Thread t : threads) t.join();

        assertThat(service.getHistory("sess-concurrent")).hasSize(threadCount);
    }

    // ── recent context ────────────────────────────────────────────────────────

    @Test
    @DisplayName("getRecentContext() returns last N messages for prompt building")
    void getRecentContext_lastN() {
        for (int i = 0; i < 10; i++) {
            service.addMessage("sess-D", msg("user", "msg " + i));
        }

        List<ConversationMessage> recent = service.getRecentContext("sess-D", 3);

        assertThat(recent).hasSize(3);
        assertThat(recent.get(2).content()).isEqualTo("msg 9");
    }
}
