/**
 * ChatInput — multi-line textarea with:
 * - Autocomplete dropdown (calls /api/query/autocomplete as user types)
 * - Keyboard shortcut: Ctrl+Enter to send
 * - Send button
 * - Character limit indicator
 */
import { useCallback, useEffect, useRef, useState } from "react";
import {
  Box, CircularProgress, ClickAwayListener, IconButton, InputBase,
  List, ListItem, ListItemButton, ListItemText, Paper, Tooltip, Typography,
} from "@mui/material";
import {
  Send as SendIcon,
  AutoFixHigh as SuggestIcon,
} from "@mui/icons-material";
import { useQuery } from "@tanstack/react-query";
import { getAutocomplete } from "@/api/queryApi";
import { useSessionStore } from "@/store/sessionStore";

const MAX_CHARS = 2000;
const AUTOCOMPLETE_DEBOUNCE_MS = 350;

interface Props {
  onSend:   (query: string) => void;
  disabled: boolean;
}

export default function ChatInput({ onSend, disabled }: Props) {
  const sessionId = useSessionStore(s => s.sessionId);
  const [value, setValue]           = useState("");
  const [showSuggestions, setShow]  = useState(false);
  const [debounced, setDebounced]   = useState("");
  const inputRef = useRef<HTMLTextAreaElement>(null);

  // Debounce autocomplete requests
  useEffect(() => {
    const t = setTimeout(() => setDebounced(value.trim()), AUTOCOMPLETE_DEBOUNCE_MS);
    return () => clearTimeout(t);
  }, [value]);

  const { data: completions = [] } = useQuery({
    queryKey: ["autocomplete", sessionId, debounced],
    queryFn:  () => getAutocomplete(sessionId, debounced),
    enabled:  debounced.length >= 4 && showSuggestions,
    staleTime: 10_000,
  });

  const handleSend = useCallback(() => {
    const q = value.trim();
    if (!q || disabled) return;
    setValue("");
    setShow(false);
    onSend(q);
  }, [value, disabled, onSend]);

  const handleKeyDown = (e: React.KeyboardEvent<HTMLTextAreaElement | HTMLInputElement>) => {
    if (e.key === "Enter" && (e.ctrlKey || e.metaKey)) {
      e.preventDefault();
      handleSend();
    }
    if (e.key === "Escape") setShow(false);
  };

  const handleSelect = (completion: string) => {
    setValue(completion);
    setShow(false);
    inputRef.current?.focus();
  };

  const remaining = MAX_CHARS - value.length;
  const overLimit = remaining < 0;

  return (
    <ClickAwayListener onClickAway={() => setShow(false)}>
      <Box sx={{ position: "relative", px: 3, pb: 2 }}>
        {/* Autocomplete dropdown */}
        {showSuggestions && completions.length > 0 && (
          <Paper
            elevation={8}
            sx={{
              position: "absolute", bottom: "100%", left: 24, right: 24,
              mb: 0.5, maxHeight: 220, overflowY: "auto", zIndex: 100,
            }}
          >
            <List dense disablePadding>
              {completions.map((c, i) => (
                <ListItem key={i} disablePadding>
                  <ListItemButton onClick={() => handleSelect(c)} sx={{ py: 0.75 }}>
                    <SuggestIcon sx={{ mr: 1.5, fontSize: 16, color: "text.disabled" }} />
                    <ListItemText primary={c} primaryTypographyProps={{ fontSize: 13 }} />
                  </ListItemButton>
                </ListItem>
              ))}
            </List>
          </Paper>
        )}

        {/* Input area */}
        <Paper
          elevation={0}
          sx={{
            display: "flex", alignItems: "flex-end", gap: 1,
            border: "1px solid", borderColor: "divider",
            borderRadius: 2, p: "6px 6px 6px 14px",
            "&:focus-within": { borderColor: "primary.main" },
          }}
        >
          <InputBase
            inputRef={inputRef}
            value={value}
            onChange={e => {
              setValue(e.target.value.slice(0, MAX_CHARS));
              setShow(true);
            }}
            onKeyDown={handleKeyDown}
            onFocus={() => value.length >= 4 && setShow(true)}
            placeholder="Ask anything about your database… (Ctrl+Enter to send)"
            multiline
            maxRows={6}
            fullWidth
            disabled={disabled}
            inputProps={{ "aria-label": "query input" }}
            sx={{ fontSize: 14, lineHeight: 1.5 }}
          />

          {/* Character counter */}
          {value.length > MAX_CHARS * 0.8 && (
            <Typography
              variant="caption"
              color={overLimit ? "error" : "text.disabled"}
              sx={{ whiteSpace: "nowrap", pb: 0.5 }}
            >
              {remaining}
            </Typography>
          )}

          {/* Send button */}
          <Tooltip title="Send (Ctrl+Enter)">
            <span>
              <IconButton
                color="primary"
                onClick={handleSend}
                disabled={disabled || !value.trim() || overLimit}
                sx={{ mb: 0.25 }}
              >
                {disabled
                  ? <CircularProgress size={20} />
                  : <SendIcon />
                }
              </IconButton>
            </span>
          </Tooltip>
        </Paper>
      </Box>
    </ClickAwayListener>
  );
}
