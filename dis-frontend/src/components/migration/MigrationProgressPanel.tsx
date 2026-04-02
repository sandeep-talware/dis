/**
 * MigrationProgressPanel — live migration monitor.
 *
 * Features:
 * - SSE auto-connect via subscribeMigrationStream with auto-reconnect on disconnect
 * - Overall progress bar + percentage
 * - Per-table progress chips: PENDING | RUNNING | SUCCESS | FAILED
 * - Scrollable live log output
 * - Cancel button (calls cancelMigration API)
 * - Transitions to "complete" state when SSE fires 'complete' event
 */
import { useCallback, useEffect, useRef, useState } from "react";
import {
  Alert, Box, Button, Chip, CircularProgress,
  Divider, LinearProgress, Paper, Tooltip, Typography,
} from "@mui/material";
import {
  Cancel as CancelIcon,
  CheckCircle as DoneIcon,
  RadioButtonChecked as RunningIcon,
  HourglassEmpty as PendingIcon,
  ErrorOutline as FailedIcon,
} from "@mui/icons-material";
import * as migrationApi from "@/api/migrationApi";
import type { MigrationPlanRequest, MigrationProgress } from "@/types";

interface Props {
  jobId:   string;
  request: MigrationPlanRequest;
  onDone:  (jobId: string) => void;
}

type TableStatus = "PENDING" | "RUNNING" | "COMPLETED" | "FAILED";

interface TableState {
  name:   string;
  status: TableStatus;
  rows:   number;
}

const STATUS_COLOR: Record<TableStatus, "default" | "primary" | "success" | "error"> = {
  PENDING:   "default",
  RUNNING:   "primary",
  COMPLETED: "success",
  FAILED:    "error",
};

const STATUS_ICON: Record<TableStatus, React.ReactNode> = {
  PENDING:   <PendingIcon sx={{ fontSize: 14 }} />,
  RUNNING:   <RunningIcon sx={{ fontSize: 14 }} />,
  COMPLETED: <DoneIcon sx={{ fontSize: 14 }} />,
  FAILED:    <FailedIcon sx={{ fontSize: 14 }} />,
};

const RECONNECT_DELAY_MS = 3_000;

export default function MigrationProgressPanel({ jobId, request, onDone }: Props) {
  const [progress, setProgress]  = useState<MigrationProgress | null>(null);
  const [logs,     setLogs]      = useState<string[]>([`[INFO] Migration job ${jobId} started.`]);
  const [tables,   setTables]    = useState<TableState[]>(
    request.tables.map(t => ({ name: t, status: "PENDING", rows: 0 }))
  );
  const [done,     setDone]      = useState(false);
  const [cancelling, setCancelling] = useState(false);
  const [error,    setError]     = useState<string | null>(null);

  const logRef       = useRef<HTMLDivElement>(null);
  const cleanupRef   = useRef<(() => void) | null>(null);

  // Auto-scroll log to bottom
  useEffect(() => {
    if (logRef.current) {
      logRef.current.scrollTop = logRef.current.scrollHeight;
    }
  }, [logs]);

  const addLog = useCallback((msg: string) => {
    const ts = new Date().toLocaleTimeString();
    setLogs(prev => [...prev, `[${ts}] ${msg}`]);
  }, []);

  const applyProgress = useCallback((p: MigrationProgress) => {
    setProgress(p);

    // Update per-table statuses from the progress events
    if (p.currentTable) {
      setTables(prev => prev.map(t => {
        if (t.name === p.currentTable) return { ...t, status: "RUNNING" };
        // If we've advanced past this table and it was RUNNING, mark COMPLETED
        const idx      = request.tables.indexOf(t.name);
        const curIdx   = request.tables.indexOf(p.currentTable!);
        if (idx < curIdx && t.status === "RUNNING") return { ...t, status: "COMPLETED" };
        return t;
      }));
      addLog(`Migrating table: ${p.currentTable} (${p.rowsDone.toLocaleString()} rows so far)`);
    }

    // Errors from the progress event
    if (p.errors?.length) {
      p.errors.forEach(e => {
        addLog(`[ERROR] ${e}`);
        setTables(prev => prev.map(t =>
          (p.currentTable && t.name === p.currentTable)
            ? { ...t, status: "FAILED" }
            : t
        ));
      });
    }
  }, [addLog, request.tables]);

  const connectSSE = useCallback(() => {
    // Clean up any previous connection
    cleanupRef.current?.();

    cleanupRef.current = migrationApi.subscribeMigrationStream(
      jobId,
      // onProgress
      (p) => {
        applyProgress(p);
      },
      // onComplete
      (p) => {
        applyProgress(p);
        // Mark all remaining RUNNING tables as completed
        setTables(prev => prev.map(t =>
          (t.status === "RUNNING" || t.status === "PENDING") && p.status === "COMPLETED"
            ? { ...t, status: "COMPLETED" }
            : t
        ));
        setDone(true);
        addLog(`[INFO] Migration ${p.status}. ${p.completedTables}/${p.totalTables} tables migrated.`);
        onDone(jobId);
      },
      // onError — auto-reconnect unless done
      (_e) => {
        if (!done) {
          addLog("[WARN] SSE connection dropped — reconnecting in 3s…");
          setTimeout(connectSSE, RECONNECT_DELAY_MS);
        }
      }
    );
  // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [jobId]);

  // Mount → connect, unmount → cleanup
  useEffect(() => {
    connectSSE();
    return () => { cleanupRef.current?.(); };
  }, [connectSSE]);

  const handleCancel = async () => {
    setCancelling(true);
    try {
      await migrationApi.cancelMigration(jobId);
      addLog("[INFO] Cancel request sent.");
      setDone(true);
      setTables(prev => prev.map(t => t.status === "PENDING" ? { ...t, status: "FAILED" } : t));
    } catch {
      setError("Failed to cancel migration. It may have already completed.");
    } finally {
      setCancelling(false);
    }
  };

  const pct  = progress?.percentComplete ?? 0;
  const status = progress?.status ?? "RUNNING";

  return (
    <Box sx={{ display: "flex", flexDirection: "column", height: "100%", gap: 2, p: 3, overflowY: "auto" }}>

      {/* Header */}
      <Box sx={{ display: "flex", alignItems: "center", justifyContent: "space-between" }}>
        <Box>
          <Typography variant="h6" fontWeight={600}>
            Migration In Progress
          </Typography>
          <Typography variant="caption" color="text.secondary" sx={{ fontFamily: "monospace" }}>
            Job ID: {jobId}
          </Typography>
        </Box>
        {!done && (
          <Button
            variant="outlined"
            color="error"
            size="small"
            startIcon={cancelling ? <CircularProgress size={14} color="inherit" /> : <CancelIcon />}
            disabled={cancelling}
            onClick={handleCancel}
          >
            {cancelling ? "Cancelling…" : "Cancel"}
          </Button>
        )}
        {done && (
          <Chip
            icon={<DoneIcon />}
            label={status}
            color={status === "COMPLETED" ? "success" : "error"}
          />
        )}
      </Box>

      {error && <Alert severity="error" onClose={() => setError(null)}>{error}</Alert>}

      {/* Overall progress */}
      <Paper variant="outlined" sx={{ p: 2, borderRadius: 2 }}>
        <Box sx={{ display: "flex", justifyContent: "space-between", mb: 1 }}>
          <Typography variant="body2" fontWeight={500}>Overall Progress</Typography>
          <Typography variant="body2" fontWeight={700} color="primary.main">
            {Math.round(pct)}%
          </Typography>
        </Box>
        <LinearProgress
          variant="determinate"
          value={pct}
          sx={{ height: 10, borderRadius: 5 }}
          color={done && status !== "COMPLETED" ? "error" : "primary"}
        />
        <Box sx={{ display: "flex", justifyContent: "space-between", mt: 1 }}>
          <Typography variant="caption" color="text.secondary">
            {progress?.completedTables ?? 0} / {progress?.totalTables ?? request.tables.length} tables
          </Typography>
          <Typography variant="caption" color="text.secondary">
            {(progress?.rowsDone ?? 0).toLocaleString()} rows
          </Typography>
          <Typography variant="caption" color="text.secondary">
            {progress?.elapsedMs ? `${(progress.elapsedMs / 1000).toFixed(1)}s elapsed` : "—"}
          </Typography>
        </Box>
      </Paper>

      {/* Per-table status chips */}
      <Box>
        <Typography variant="body2" fontWeight={600} sx={{ mb: 1 }}>
          Tables
        </Typography>
        <Box sx={{ display: "flex", flexWrap: "wrap", gap: 1 }}>
          {tables.map(t => (
            <Tooltip key={t.name} title={`${t.rows.toLocaleString()} rows`}>
              <Chip
                icon={<Box sx={{ display: "flex", ml: 0.5 }}>{STATUS_ICON[t.status]}</Box>}
                label={t.name}
                color={STATUS_COLOR[t.status]}
                size="small"
                variant={t.status === "RUNNING" ? "filled" : "outlined"}
                sx={{ fontFamily: "monospace", fontSize: 12 }}
              />
            </Tooltip>
          ))}
        </Box>
      </Box>

      <Divider />

      {/* Live log */}
      <Box sx={{ flex: 1, display: "flex", flexDirection: "column", minHeight: 160 }}>
        <Typography variant="body2" fontWeight={600} sx={{ mb: 0.5 }}>
          Live Log
        </Typography>
        <Box
          ref={logRef}
          sx={{
            flex:        1,
            overflowY:   "auto",
            bgcolor:     "background.default",
            border:      "1px solid",
            borderColor: "divider",
            borderRadius: 1,
            p:           1.5,
            fontFamily:  "monospace",
            fontSize:    12,
            lineHeight:  1.8,
            minHeight:   120,
            maxHeight:   240,
          }}
        >
          {logs.map((line, i) => (
            <Box
              key={i}
              component="div"
              sx={{
                color: line.includes("[ERROR]") ? "error.main"
                  : line.includes("[WARN]") ? "warning.main"
                  : "text.secondary",
              }}
            >
              {line}
            </Box>
          ))}
          {!done && (
            <Box sx={{ display: "flex", alignItems: "center", gap: 1, mt: 0.5 }}>
              <CircularProgress size={10} />
              <Typography variant="caption" color="text.disabled">Streaming…</Typography>
            </Box>
          )}
        </Box>
      </Box>
    </Box>
  );
}
