/**
 * JsonCellRenderer — renders a JSON value inside a DataGrid cell.
 *
 * - Shows truncated preview (first 60 chars)
 * - Click → opens a full modal with syntax-highlighted JSON tree
 * - Uses a lightweight recursive renderer (no extra dependencies)
 */
import { useState } from "react";
import {
  Box, Dialog, DialogContent, DialogTitle, IconButton,
  Tooltip, Typography, useTheme,
} from "@mui/material";
import {
  Close as CloseIcon,
  DataObject as JsonIcon,
} from "@mui/icons-material";

interface Props {
  value:      unknown;
  columnName?: string;
}

// ── Lightweight JSON Tree ─────────────────────────────────────────────────────

function JsonNode({ data, depth = 0 }: { data: unknown; depth?: number }) {
  const [collapsed, setCollapsed] = useState(depth > 1);
  const theme = useTheme();
  const isDark = theme.palette.mode === "dark";

  const colours = {
    key:     isDark ? "#79c0ff" : "#0550ae",
    string:  isDark ? "#a5d6ff" : "#0a3069",
    number:  isDark ? "#79c0ff" : "#0550ae",
    boolean: isDark ? "#ff7b72" : "#cf222e",
    null:    isDark ? "#8b949e" : "#6e7781",
    bracket: isDark ? "#c9d1d9" : "#24292f",
  };

  if (data === null) return <span style={{ color: colours.null }}>null</span>;
  if (typeof data === "boolean") return <span style={{ color: colours.boolean }}>{String(data)}</span>;
  if (typeof data === "number") return <span style={{ color: colours.number }}>{String(data)}</span>;
  if (typeof data === "string") return <span style={{ color: colours.string }}>"{data}"</span>;

  if (Array.isArray(data)) {
    if (data.length === 0) return <span style={{ color: colours.bracket }}>[]</span>;
    return (
      <span>
        <span
          style={{ color: colours.bracket, cursor: "pointer" }}
          onClick={() => setCollapsed(c => !c)}
        >
          {collapsed ? `[…${data.length}]` : "["}
        </span>
        {!collapsed && (
          <Box component="span" sx={{ display: "block", ml: 2 }}>
            {data.map((item, i) => (
              <Box component="span" key={i} sx={{ display: "block" }}>
                <JsonNode data={item} depth={depth + 1} />
                {i < data.length - 1 && <span style={{ color: colours.bracket }}>,</span>}
              </Box>
            ))}
            <span style={{ color: colours.bracket }}>]</span>
          </Box>
        )}
      </span>
    );
  }

  if (typeof data === "object") {
    const entries = Object.entries(data as Record<string, unknown>);
    if (entries.length === 0) return <span style={{ color: colours.bracket }}>{"{}"}</span>;
    return (
      <span>
        <span
          style={{ color: colours.bracket, cursor: "pointer" }}
          onClick={() => setCollapsed(c => !c)}
        >
          {collapsed ? `{…${entries.length}}` : "{"}
        </span>
        {!collapsed && (
          <Box component="span" sx={{ display: "block", ml: 2 }}>
            {entries.map(([k, v], i) => (
              <Box component="span" key={k} sx={{ display: "block" }}>
                <span style={{ color: colours.key }}>"{k}"</span>
                <span style={{ color: colours.bracket }}>: </span>
                <JsonNode data={v} depth={depth + 1} />
                {i < entries.length - 1 && <span style={{ color: colours.bracket }}>,</span>}
              </Box>
            ))}
            <span style={{ color: colours.bracket }}>{"}"}</span>
          </Box>
        )}
      </span>
    );
  }

  return <span>{String(data)}</span>;
}

// ── Cell Renderer ─────────────────────────────────────────────────────────────

export default function JsonCellRenderer({ value, columnName }: Props) {
  const [open, setOpen] = useState(false);

  if (value === null || value === undefined) {
    return <span style={{ opacity: 0.4 }}>NULL</span>;
  }

  const preview = (() => {
    try {
      const str = typeof value === "string" ? value : JSON.stringify(value);
      return str.length > 60 ? str.slice(0, 60) + "…" : str;
    } catch {
      return String(value);
    }
  })();

  const parsed = (() => {
    if (typeof value === "object") return value;
    try { return JSON.parse(value as string); } catch { return value; }
  })();

  return (
    <>
      <Tooltip title="Click to expand JSON">
        <Box
          onClick={() => setOpen(true)}
          sx={{
            display: "flex", alignItems: "center", gap: 0.5,
            cursor: "pointer", overflow: "hidden",
            "&:hover": { color: "primary.main" },
          }}
        >
          <JsonIcon sx={{ fontSize: 14, flexShrink: 0, opacity: 0.6 }} />
          <Typography
            variant="caption"
            sx={{ fontFamily: "monospace", overflow: "hidden", textOverflow: "ellipsis", whiteSpace: "nowrap" }}
          >
            {preview}
          </Typography>
        </Box>
      </Tooltip>

      <Dialog open={open} onClose={() => setOpen(false)} maxWidth="md" fullWidth>
        <DialogTitle sx={{ display: "flex", alignItems: "center", justifyContent: "space-between", pb: 1 }}>
          <Box sx={{ display: "flex", alignItems: "center", gap: 1 }}>
            <JsonIcon color="primary" />
            <Typography variant="subtitle1">{columnName ?? "JSON Value"}</Typography>
          </Box>
          <IconButton size="small" onClick={() => setOpen(false)}>
            <CloseIcon />
          </IconButton>
        </DialogTitle>
        <DialogContent dividers>
          <Box
            sx={{
              fontFamily: "monospace", fontSize: 13, lineHeight: 1.6,
              overflowX: "auto", p: 1,
              bgcolor: "action.hover", borderRadius: 1,
            }}
          >
            <JsonNode data={parsed} depth={0} />
          </Box>
        </DialogContent>
      </Dialog>
    </>
  );
}
