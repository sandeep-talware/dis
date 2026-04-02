/**
 * RecentQueriesWidget — compact history table for the Dashboard.
 *
 * Columns: time | query preview | connection | status | duration
 * Click a row → sends the query to ChatPage via sessionStore.
 */
import { useCallback } from "react";
import { useNavigate } from "react-router-dom";
import {
  Box, Chip, IconButton, Skeleton, Table, TableBody,
  TableCell, TableHead, TableRow, Tooltip, Typography,
} from "@mui/material";
import { PlayArrow as RunIcon, OpenInNew as OpenIcon } from "@mui/icons-material";
import type { RecentQuery } from "@/api/dashboardApi";
import { useSessionStore } from "@/store/sessionStore";
import { useConnectionStore } from "@/store/connectionStore";
import { executeQuery } from "@/api/queryApi";
import type { ConversationMessage } from "@/types";

interface Props {
  queries:  RecentQuery[];
  loading:  boolean;
}

const STATUS_COLORS: Record<string, "success" | "error" | "warning" | "default"> = {
  SUCCESS: "success",
  ERROR:   "error",
  FAILED:  "error",
  RUNNING: "warning",
  PENDING: "default",
};

function fmtTime(iso: string): string {
  try {
    return new Date(iso).toLocaleTimeString([], { hour: "2-digit", minute: "2-digit" });
  } catch { return "—"; }
}

function fmtDuration(ms: number): string {
  if (ms < 1000) return `${ms}ms`;
  return `${(ms / 1000).toFixed(1)}s`;
}

function truncate(s: string, max = 60): string {
  return s.length > max ? `${s.slice(0, max)}…` : s;
}

export default function RecentQueriesWidget({ queries, loading }: Props) {
  const navigate        = useNavigate();
  const sessionId       = useSessionStore(s => s.sessionId);
  const addMessage      = useSessionStore(s => s.addMessage);
  const activeConnId    = useConnectionStore(s => s.activeConnectionId);

  const handleReRun = useCallback((q: RecentQuery) => {
    const userMsg: ConversationMessage = {
      role:      "user",
      content:   q.query,
      timestamp: new Date().toISOString(),
    };
    addMessage(userMsg);
    executeQuery(sessionId, q.query, activeConnId ?? q.connectionId)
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
  }, [sessionId, addMessage, activeConnId, navigate]);

  if (loading) {
    return (
      <Box>
        {[...Array(5)].map((_, i) => (
          <Skeleton key={i} variant="rectangular" height={40} sx={{ mb: 0.5, borderRadius: 1 }} />
        ))}
      </Box>
    );
  }

  if (!queries.length) {
    return (
      <Box sx={{ textAlign: "center", py: 4, opacity: 0.5 }}>
        <Typography variant="body2" color="text.secondary">No recent queries yet.</Typography>
      </Box>
    );
  }

  return (
    <Box sx={{ overflowX: "auto" }}>
      <Table size="small" sx={{ minWidth: 560 }}>
        <TableHead>
          <TableRow>
            {["Time", "Query", "Connection", "Status", "Duration", ""].map(h => (
              <TableCell
                key={h}
                sx={{ fontWeight: 600, fontSize: 12, color: "text.secondary", py: 1 }}
              >
                {h}
              </TableCell>
            ))}
          </TableRow>
        </TableHead>
        <TableBody>
          {queries.map((q) => (
            <TableRow
              key={q.id}
              hover
              sx={{ cursor: "pointer", "&:last-child td": { border: 0 } }}
              onClick={() => handleReRun(q)}
            >
              <TableCell sx={{ whiteSpace: "nowrap", fontSize: 12, color: "text.secondary", py: 0.75 }}>
                {fmtTime(q.timestamp)}
              </TableCell>
              <TableCell sx={{ fontSize: 13, py: 0.75, maxWidth: 280 }}>
                <Tooltip title={q.query} placement="top-start">
                  <span>{truncate(q.query)}</span>
                </Tooltip>
              </TableCell>
              <TableCell sx={{ fontSize: 12, py: 0.75 }}>
                <Typography variant="caption" sx={{ fontFamily: "monospace", color: "text.secondary" }}>
                  {q.connectionName}
                </Typography>
              </TableCell>
              <TableCell sx={{ py: 0.75 }}>
                <Chip
                  label={q.status}
                  size="small"
                  color={STATUS_COLORS[q.status] ?? "default"}
                  sx={{ fontSize: 11, height: 20 }}
                />
              </TableCell>
              <TableCell sx={{ fontSize: 12, color: "text.secondary", py: 0.75, whiteSpace: "nowrap" }}>
                {fmtDuration(q.durationMs)}
              </TableCell>
              <TableCell sx={{ py: 0.75 }}>
                <Box sx={{ display: "flex" }}>
                  <Tooltip title="Re-run in Chat">
                    <IconButton size="small" onClick={(e) => { e.stopPropagation(); handleReRun(q); }}>
                      <RunIcon sx={{ fontSize: 16 }} />
                    </IconButton>
                  </Tooltip>
                </Box>
              </TableCell>
            </TableRow>
          ))}
        </TableBody>
      </Table>
    </Box>
  );
}
