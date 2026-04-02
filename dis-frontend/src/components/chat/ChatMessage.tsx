/**
 * ChatMessage — renders a single conversation turn.
 *
 * User messages: right-aligned blue bubble.
 * Assistant messages: left-aligned with avatar, explanation text, and ResultRenderer.
 * System/error messages: centred muted text.
 */
import { Box, Chip, Paper, Skeleton, Typography } from "@mui/material";
import { Person as UserIcon, SmartToy as BotIcon } from "@mui/icons-material";
import type { ConversationMessage } from "@/types";
import ResultRenderer from "@/components/results/ResultRenderer";

interface Props {
  message:    ConversationMessage;
  isLoading?: boolean;
}

export default function ChatMessage({ message, isLoading }: Props) {
  const isUser   = message.role === "user";
  const isSystem = message.role === "system";

  // System / error messages
  if (isSystem) {
    return (
      <Box sx={{ textAlign: "center", my: 1 }}>
        <Typography variant="caption" color="text.disabled">{message.content}</Typography>
      </Box>
    );
  }

  // Loading skeleton for incoming assistant message
  if (isLoading && !isUser) {
    return (
      <Box sx={{ display: "flex", gap: 1, mb: 2 }}>
        <Box sx={{
          width: 32, height: 32, borderRadius: "50%", bgcolor: "primary.main",
          display: "flex", alignItems: "center", justifyContent: "center", flexShrink: 0,
        }}>
          <BotIcon sx={{ fontSize: 18, color: "white" }} />
        </Box>
        <Box sx={{ flex: 1, maxWidth: "80%" }}>
          <Skeleton width="60%" height={16} />
          <Skeleton width="90%" height={16} sx={{ mt: 0.5 }} />
          <Skeleton width="40%" height={16} sx={{ mt: 0.5 }} />
        </Box>
      </Box>
    );
  }

  // User message — right-aligned blue bubble
  if (isUser) {
    return (
      <Box sx={{ display: "flex", justifyContent: "flex-end", mb: 1.5 }}>
        <Paper
          elevation={0}
          sx={{
            px: 2, py: 1, maxWidth: "75%",
            bgcolor: "primary.main",
            color: "primary.contrastText",
            borderRadius: "16px 16px 4px 16px",
          }}
        >
          <Typography variant="body2" sx={{ whiteSpace: "pre-wrap", wordBreak: "break-word" }}>
            {message.content}
          </Typography>
        </Paper>
        <Box sx={{
          width: 32, height: 32, borderRadius: "50%", bgcolor: "grey.600",
          display: "flex", alignItems: "center", justifyContent: "center",
          ml: 1, mt: 0.25, flexShrink: 0,
        }}>
          <UserIcon sx={{ fontSize: 18, color: "white" }} />
        </Box>
      </Box>
    );
  }

  // Assistant message — left-aligned with bot avatar
  const result = message.result;
  const hasData = result?.data && (result.data.rows.length > 0 || result.data.status === "FAILED");

  return (
    <Box sx={{ display: "flex", gap: 1, mb: 2, alignItems: "flex-start" }}>
      {/* Avatar */}
      <Box sx={{
        width: 32, height: 32, borderRadius: "50%", bgcolor: "primary.main",
        display: "flex", alignItems: "center", justifyContent: "center",
        flexShrink: 0, mt: 0.25,
      }}>
        <BotIcon sx={{ fontSize: 18, color: "white" }} />
      </Box>

      {/* Content area */}
      <Box sx={{ flex: 1, maxWidth: "94%", minWidth: 0 }}>
        {/* Explanation / clarification text */}
        {message.content && (
          <Typography
            variant="body2"
            sx={{ mb: hasData ? 1 : 0, whiteSpace: "pre-wrap", wordBreak: "break-word" }}
          >
            {message.content}
          </Typography>
        )}

        {/* Result data rendered via smart ResultRenderer */}
        {result?.data && (
          <Box
            sx={{
              border: "1px solid",
              borderColor: "divider",
              borderRadius: 1,
              overflow: "hidden",
              maxHeight: 480,
              display: "flex",
              flexDirection: "column",
            }}
          >
            <ResultRenderer result={result.data} />
          </Box>
        )}

        {/* Tool badge */}
        {result?.toolUsed && (
          <Box sx={{ display: "flex", gap: 0.5, mt: 0.75 }}>
            <Chip
              label={result.toolUsed}
              size="small"
              variant="outlined"
              sx={{ fontSize: 10, height: 20 }}
            />
            {result.data?.executionTimeMs != null && result.data.executionTimeMs > 0 && (
              <Chip
                label={`${result.data.executionTimeMs}ms`}
                size="small"
                variant="outlined"
                sx={{ fontSize: 10, height: 20 }}
              />
            )}
          </Box>
        )}
      </Box>
    </Box>
  );
}
