/**
 * ChatPage — main chat interface page.
 *
 * Assembles: ChatContainer + ChatInput.
 * Owns the mutation that sends queries to the backend and
 * updates the local conversation store.
 */
import { useCallback } from "react";
import { Alert, Box, Snackbar } from "@mui/material";
import { useMutation } from "@tanstack/react-query";
import { executeQuery } from "@/api/queryApi";
import { useSessionStore } from "@/store/sessionStore";
import { useConnectionStore } from "@/store/connectionStore";
import ChatContainer from "@/components/chat/ChatContainer";
import ChatInput from "@/components/chat/ChatInput";
import type { ConversationMessage, QueryResponse } from "@/types";
import { useState } from "react";

export default function ChatPage() {
  const sessionId          = useSessionStore(s => s.sessionId);
  const messages           = useSessionStore(s => s.messages);
  const addMessage         = useSessionStore(s => s.addMessage);
  const activeConnectionId = useConnectionStore(s => s.activeConnectionId);
  const [errorMsg, setErrorMsg] = useState<string | null>(null);

  const queryMutation = useMutation({
    mutationFn: (query: string) =>
      executeQuery(sessionId, query, activeConnectionId ?? undefined),

    onMutate: (query: string) => {
      // Optimistically add user message
      const userMsg: ConversationMessage = {
        role:      "user",
        content:   query,
        timestamp: new Date().toISOString(),
      };
      addMessage(userMsg);
    },

    onSuccess: (response: QueryResponse) => {
      const content = response.needsClarification
        ? (response.clarificationQuestion ?? "Could you clarify your question?")
        : (response.explanation ?? "Done.");

      const assistantMsg: ConversationMessage = {
        role:      "assistant",
        content,
        timestamp: new Date().toISOString(),
        result:    response,
      };
      addMessage(assistantMsg);
    },

    onError: (error: unknown) => {
      const msg = (error as { message?: string })?.message ?? "An error occurred. Please try again.";
      setErrorMsg(msg);
      const errMsg: ConversationMessage = {
        role:      "assistant",
        content:   `Error: ${msg}`,
        timestamp: new Date().toISOString(),
      };
      addMessage(errMsg);
    },
  });

  const handleSend = useCallback((query: string) => {
    if (!activeConnectionId) {
      setErrorMsg("Please select and activate a database connection first.");
      return;
    }
    queryMutation.mutate(query);
  }, [activeConnectionId, queryMutation]);

  const handleSuggestionClick = useCallback((suggestion: string) => {
    handleSend(suggestion);
  }, [handleSend]);

  return (
    <Box sx={{ display: "flex", flexDirection: "column", height: "100%", overflow: "hidden" }}>
      <ChatContainer
        messages={messages}
        isLoading={queryMutation.isPending}
        onSuggestionClick={handleSuggestionClick}
      />

      <Box sx={{ borderTop: "1px solid", borderColor: "divider", pt: 1 }}>
        <ChatInput
          onSend={handleSend}
          disabled={queryMutation.isPending}
        />
      </Box>

      {/* Error snackbar */}
      <Snackbar
        open={!!errorMsg}
        autoHideDuration={6000}
        onClose={() => setErrorMsg(null)}
        anchorOrigin={{ vertical: "bottom", horizontal: "center" }}
      >
        <Alert severity="error" onClose={() => setErrorMsg(null)} sx={{ width: "100%" }}>
          {errorMsg}
        </Alert>
      </Snackbar>
    </Box>
  );
}
