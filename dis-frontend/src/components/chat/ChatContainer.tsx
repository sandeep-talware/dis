/**
 * ChatContainer — scrollable, auto-scrolling message list.
 * Auto-scrolls to bottom when new messages are added.
 */
import { useEffect, useRef } from "react";
import { Box, Typography } from "@mui/material";
import { Chat as ChatIcon } from "@mui/icons-material";
import type { ConversationMessage } from "@/types";
import ChatMessage from "./ChatMessage";
import SuggestionChips from "./SuggestionChips";

interface Props {
  messages:    ConversationMessage[];
  isLoading:   boolean;
  onSuggestionClick: (suggestion: string) => void;
}

export default function ChatContainer({ messages, isLoading, onSuggestionClick }: Props) {
  const bottomRef = useRef<HTMLDivElement>(null);

  // Auto-scroll to bottom on new messages
  useEffect(() => {
    bottomRef.current?.scrollIntoView({ behavior: "smooth" });
  }, [messages, isLoading]);

  const lastMessage = messages[messages.length - 1];
  const suggestions = lastMessage?.role === "assistant" && lastMessage.result?.suggestions
    ? lastMessage.result.suggestions
    : [];

  // Empty state
  if (messages.length === 0) {
    return (
      <Box sx={{
        flex: 1, display: "flex", flexDirection: "column",
        alignItems: "center", justifyContent: "center",
        gap: 2, opacity: 0.6,
      }}>
        <ChatIcon sx={{ fontSize: 56, color: "text.disabled" }} />
        <Box sx={{ textAlign: "center" }}>
          <Typography variant="h6" color="text.secondary" gutterBottom>
            Start a conversation
          </Typography>
          <Typography variant="body2" color="text.disabled">
            Ask anything about your database — in plain English.
          </Typography>
          <Typography variant="body2" color="text.disabled" sx={{ mt: 0.5 }}>
            e.g. "Show me all orders from last month"
          </Typography>
        </Box>
      </Box>
    );
  }

  return (
    <Box sx={{ flex: 1, overflowY: "auto", px: 3, py: 2, display: "flex", flexDirection: "column", gap: 0 }}>
      {messages.map((msg, i) => (
        <ChatMessage
          key={i}
          message={msg}
          isLoading={isLoading && i === messages.length - 1 && msg.role === "assistant"}
        />
      ))}

      {/* Loading indicator for in-flight AI call */}
      {isLoading && (lastMessage?.role === "user" || !lastMessage) && (
        <ChatMessage
          message={{ role: "assistant", content: "", timestamp: new Date().toISOString() }}
          isLoading
        />
      )}

      {/* Follow-up suggestions */}
      {!isLoading && suggestions.length > 0 && (
        <SuggestionChips
          suggestions={suggestions}
          onSelect={onSuggestionClick}
          disabled={isLoading}
        />
      )}

      <div ref={bottomRef} />
    </Box>
  );
}
