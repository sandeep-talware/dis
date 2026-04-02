/**
 * SavedQueryCard — MUI Card displaying a single saved query.
 *
 * Features:
 * - Tag chips (colorful, palette derived from tag text hash)
 * - Usage count + created date
 * - Actions: Run (→ ChatPage), Copy SQL, Edit (inline name/tags), Delete
 * - Hover reveal for secondary actions
 */
import { useCallback, useState } from "react";
import { useNavigate } from "react-router-dom";
import {
  Box, Button, Card, CardActions, CardContent,
  Chip, Dialog, DialogActions, DialogContent, DialogTitle,
  Divider, IconButton, Stack, TextField, Tooltip, Typography,
} from "@mui/material";
import {
  PlayArrow as RunIcon,
  ContentCopy as CopyIcon,
  Edit as EditIcon,
  Delete as DeleteIcon,
  Check as CheckIcon,
  LocalOffer as TagIcon,
  AccessTime as TimeIcon,
  RepeatOne as UsageIcon,
} from "@mui/icons-material";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import * as savedQueryApi from "@/api/savedQueryApi";
import { useSessionStore } from "@/store/sessionStore";
import { useConnectionStore } from "@/store/connectionStore";
import { executeQuery } from "@/api/queryApi";
import type { SavedQuery, ConversationMessage } from "@/types";

interface Props {
  query: SavedQuery;
}

/** Deterministic pastel colour from string hash */
function tagColor(tag: string): string {
  let hash = 0;
  for (let i = 0; i < tag.length; i++) hash = tag.charCodeAt(i) + ((hash << 5) - hash);
  const hue = Math.abs(hash) % 360;
  return `hsl(${hue}, 55%, 65%)`;
}

function fmtDate(iso: string): string {
  try { return new Date(iso).toLocaleDateString(); } catch { return "—"; }
}

export default function SavedQueryCard({ query }: Props) {
  const navigate        = useNavigate();
  const qc              = useQueryClient();
  const sessionId       = useSessionStore(s => s.sessionId);
  const addMessage      = useSessionStore(s => s.addMessage);
  const activeConnId    = useConnectionStore(s => s.activeConnectionId);

  const [copied,       setCopied]       = useState(false);
  const [editOpen,     setEditOpen]     = useState(false);
  const [deleteOpen,   setDeleteOpen]   = useState(false);
  const [editName,     setEditName]     = useState(query.name);
  const [editDesc,     setEditDesc]     = useState(query.description ?? "");
  const [editTags,     setEditTags]     = useState(query.tags.join(", "));

  // ── Mutations ──────────────────────────────────────────────────────────────

  const updateMutation = useMutation({
    mutationFn: () => savedQueryApi.updateSavedQuery(query.id, {
      name:        editName.trim(),
      description: editDesc.trim() || undefined,
      tags:        editTags.split(",").map(t => t.trim()).filter(Boolean),
    }),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ["saved-queries"] });
      setEditOpen(false);
    },
  });

  const deleteMutation = useMutation({
    mutationFn: () => savedQueryApi.deleteSavedQuery(query.id),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ["saved-queries"] });
      setDeleteOpen(false);
    },
  });

  // ── Handlers ──────────────────────────────────────────────────────────────

  const handleRun = useCallback(async () => {
    // Increment usage counter (fire-and-forget)
    savedQueryApi.incrementUsage(query.id).catch(() => {});

    const userMsg: ConversationMessage = {
      role:      "user",
      content:   query.naturalLanguageQuery,
      timestamp: new Date().toISOString(),
    };
    addMessage(userMsg);

    executeQuery(sessionId, query.naturalLanguageQuery, activeConnId ?? query.connectionId)
      .then(result => {
        addMessage({
          role:      "assistant",
          content:   result.explanation ?? "Done.",
          timestamp: new Date().toISOString(),
          result,
        });
      })
      .catch(() => {});

    navigate("/chat");
  }, [query, sessionId, addMessage, activeConnId, navigate]);

  const handleCopy = useCallback(() => {
    if (query.generatedSql) {
      navigator.clipboard.writeText(query.generatedSql);
      setCopied(true);
      setTimeout(() => setCopied(false), 2000);
    }
  }, [query.generatedSql]);

  // ── Render ─────────────────────────────────────────────────────────────────

  return (
    <>
      <Card
        elevation={0}
        sx={{
          border:     "1px solid",
          borderColor:"divider",
          borderRadius: 2,
          display:    "flex",
          flexDirection: "column",
          height:     "100%",
          transition: "transform 0.15s ease, box-shadow 0.15s ease",
          "&:hover":  { transform: "translateY(-2px)", boxShadow: 4 },
        }}
      >
        <CardContent sx={{ flex: 1, pb: 1 }}>
          {/* Name */}
          <Typography variant="subtitle1" fontWeight={700} noWrap gutterBottom>
            {query.name}
          </Typography>

          {/* Description */}
          {query.description && (
            <Typography
              variant="body2"
              color="text.secondary"
              sx={{
                display:            "-webkit-box",
                WebkitLineClamp:    2,
                WebkitBoxOrient:    "vertical",
                overflow:           "hidden",
                mb:                 1,
              }}
            >
              {query.description}
            </Typography>
          )}

          {/* Natural language query preview */}
          <Box
            sx={{
              bgcolor:     "action.hover",
              borderRadius: 1,
              px:          1.5, py: 1,
              mb:          1.5,
            }}
          >
            <Typography
              variant="body2"
              sx={{
                fontStyle:          "italic",
                color:              "text.secondary",
                display:            "-webkit-box",
                WebkitLineClamp:    2,
                WebkitBoxOrient:    "vertical",
                overflow:           "hidden",
                fontSize:           13,
              }}
            >
              "{query.naturalLanguageQuery}"
            </Typography>
          </Box>

          {/* Tags */}
          {query.tags.length > 0 && (
            <Box sx={{ display: "flex", flexWrap: "wrap", gap: 0.5, mb: 1.5 }}>
              <TagIcon sx={{ fontSize: 14, color: "text.disabled", alignSelf: "center" }} />
              {query.tags.map(tag => (
                <Chip
                  key={tag}
                  label={tag}
                  size="small"
                  sx={{
                    fontSize:  11,
                    height:    20,
                    bgcolor:   `${tagColor(tag)}22`,
                    color:     tagColor(tag),
                    border:    `1px solid ${tagColor(tag)}66`,
                    fontWeight: 600,
                  }}
                />
              ))}
            </Box>
          )}

          {/* Meta row */}
          <Box sx={{ display: "flex", gap: 2, flexWrap: "wrap" }}>
            <Box sx={{ display: "flex", alignItems: "center", gap: 0.5 }}>
              <UsageIcon sx={{ fontSize: 13, color: "text.disabled" }} />
              <Typography variant="caption" color="text.secondary">
                Used {query.usageCount}×
              </Typography>
            </Box>
            <Box sx={{ display: "flex", alignItems: "center", gap: 0.5 }}>
              <TimeIcon sx={{ fontSize: 13, color: "text.disabled" }} />
              <Typography variant="caption" color="text.secondary">
                {fmtDate(query.createdAt)}
              </Typography>
            </Box>
          </Box>
        </CardContent>

        <Divider />

        <CardActions sx={{ px: 1.5, py: 1, justifyContent: "space-between" }}>
          {/* Primary action */}
          <Button
            variant="contained"
            size="small"
            startIcon={<RunIcon />}
            onClick={handleRun}
            sx={{ borderRadius: 1.5, fontWeight: 600 }}
          >
            Run
          </Button>

          {/* Secondary actions */}
          <Stack direction="row" spacing={0.5}>
            <Tooltip title={query.generatedSql ? (copied ? "Copied!" : "Copy SQL") : "No SQL generated yet"}>
              <span>
                <IconButton
                  size="small"
                  disabled={!query.generatedSql}
                  onClick={handleCopy}
                >
                  {copied ? <CheckIcon sx={{ fontSize: 16, color: "success.main" }} /> : <CopyIcon sx={{ fontSize: 16 }} />}
                </IconButton>
              </span>
            </Tooltip>
            <Tooltip title="Edit">
              <IconButton size="small" onClick={() => setEditOpen(true)}>
                <EditIcon sx={{ fontSize: 16 }} />
              </IconButton>
            </Tooltip>
            <Tooltip title="Delete">
              <IconButton size="small" color="error" onClick={() => setDeleteOpen(true)}>
                <DeleteIcon sx={{ fontSize: 16 }} />
              </IconButton>
            </Tooltip>
          </Stack>
        </CardActions>
      </Card>

      {/* Edit dialog */}
      <Dialog open={editOpen} onClose={() => setEditOpen(false)} maxWidth="xs" fullWidth>
        <DialogTitle>Edit Saved Query</DialogTitle>
        <DialogContent sx={{ display: "flex", flexDirection: "column", gap: 2, pt: "12px !important" }}>
          <TextField
            label="Name"
            value={editName}
            onChange={e => setEditName(e.target.value)}
            fullWidth size="small"
          />
          <TextField
            label="Description"
            value={editDesc}
            onChange={e => setEditDesc(e.target.value)}
            fullWidth size="small" multiline rows={2}
          />
          <TextField
            label="Tags (comma-separated)"
            value={editTags}
            onChange={e => setEditTags(e.target.value)}
            fullWidth size="small"
            helperText="e.g. finance, daily, reporting"
          />
        </DialogContent>
        <DialogActions>
          <Button onClick={() => setEditOpen(false)}>Cancel</Button>
          <Button
            variant="contained"
            disabled={!editName.trim() || updateMutation.isPending}
            onClick={() => updateMutation.mutate()}
          >
            Save
          </Button>
        </DialogActions>
      </Dialog>

      {/* Delete confirm dialog */}
      <Dialog open={deleteOpen} onClose={() => setDeleteOpen(false)} maxWidth="xs" fullWidth>
        <DialogTitle>Delete Saved Query?</DialogTitle>
        <DialogContent>
          <Typography variant="body2">
            Are you sure you want to delete <strong>{query.name}</strong>? This cannot be undone.
          </Typography>
        </DialogContent>
        <DialogActions>
          <Button onClick={() => setDeleteOpen(false)}>Cancel</Button>
          <Button
            color="error"
            variant="contained"
            disabled={deleteMutation.isPending}
            onClick={() => deleteMutation.mutate()}
          >
            Delete
          </Button>
        </DialogActions>
      </Dialog>
    </>
  );
}
