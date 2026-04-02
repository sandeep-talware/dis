/**
 * JsonViewer — full-page JSON tree renderer.
 *
 * Features:
 *  - Recursive tree with expand/collapse per node
 *  - Expand all / Collapse all buttons
 *  - Search highlights matching keys and values
 *  - Copy path on hover (dot-notation)
 *  - Syntax highlighting (dark + light mode aware)
 *  - Download as JSON button
 */
import { useCallback, useMemo, useRef, useState } from "react";
import {
  Box, Chip, Collapse, IconButton, InputAdornment,
  TextField, Tooltip, Typography,
} from "@mui/material";
import {
  ContentCopy as CopyIcon,
  UnfoldLess as CollapseIcon,
  UnfoldMore as ExpandIcon,
  Search as SearchIcon,
  FileDownload as DownloadIcon,
  CheckCircle as OkIcon,
} from "@mui/icons-material";
import { useTheme } from "@mui/material/styles";

interface Props {
  data:      unknown;
  title?:    string;
  filename?: string;
}

// ── Colour palette ────────────────────────────────────────────────────────────

function useJsonColours() {
  const theme = useTheme();
  const isDark = theme.palette.mode === "dark";
  return {
    key:     isDark ? "#79c0ff" : "#0550ae",
    string:  isDark ? "#a5d6ff" : "#0a3069",
    number:  isDark ? "#f9826c" : "#c24e00",
    boolean: isDark ? "#ff7b72" : "#cf222e",
    null:    isDark ? "#6e7781" : "#8c959f",
    bracket: isDark ? "#c9d1d9" : "#24292f",
    hover:   isDark ? "rgba(255,255,255,0.05)" : "rgba(0,0,0,0.04)",
  };
}

// ── Recursive JSON node ───────────────────────────────────────────────────────

interface NodeProps {
  data:       unknown;
  path:       string;
  depth:      number;
  expanded:   boolean;
  searchTerm: string;
  onCopy:     (path: string) => void;
}

function matchesSearch(value: unknown, term: string): boolean {
  if (!term) return false;
  const s = typeof value === "object" ? JSON.stringify(value) : String(value);
  return s.toLowerCase().includes(term.toLowerCase());
}

function JsonNodeComponent({ data, path, depth, expanded, searchTerm, onCopy }: NodeProps) {
  const [open, setOpen] = useState(expanded);
  const [hovering, setHovering] = useState(false);
  const colours = useJsonColours();

  // Sync with parent expand/collapse-all
  const prevExpanded = useRef(expanded);
  if (prevExpanded.current !== expanded) {
    prevExpanded.current = expanded;
    setOpen(expanded);
  }

  const highlighted = searchTerm && matchesSearch(data, searchTerm);

  if (data === null) {
    return (
      <Box
        component="span"
        sx={{ bgcolor: highlighted ? "warning.light" : "transparent", borderRadius: 0.5 }}
      >
        <span style={{ color: colours.null }}>null</span>
      </Box>
    );
  }
  if (typeof data === "boolean") {
    return <span style={{ color: colours.boolean, background: highlighted ? "#ffe58f" : "transparent" }}>{String(data)}</span>;
  }
  if (typeof data === "number") {
    return <span style={{ color: colours.number }}>{String(data)}</span>;
  }
  if (typeof data === "string") {
    return (
      <span
        style={{
          color: colours.string,
          background: highlighted ? (colours.bracket === "#24292f" ? "#ffe58f" : "#3b2e00") : "transparent",
        }}
      >
        "{data}"
      </span>
    );
  }

  const isArray = Array.isArray(data);
  const entries: Array<[string, unknown]> = isArray
    ? (data as unknown[]).map((v, i) => [String(i), v])
    : Object.entries(data as Record<string, unknown>);

  const openBracket = isArray ? "[" : "{";
  const closeBracket = isArray ? "]" : "}";

  return (
    <span>
      {/* Toggle button */}
      <Box
        component="span"
        onMouseEnter={() => setHovering(true)}
        onMouseLeave={() => setHovering(false)}
        sx={{ display: "inline-flex", alignItems: "center" }}
      >
        <span
          style={{ color: colours.bracket, cursor: "pointer", userSelect: "none" }}
          onClick={() => setOpen(o => !o)}
        >
          {open ? openBracket : `${openBracket}…${entries.length}${closeBracket}`}
        </span>

        {/* Copy path button shown on hover */}
        {hovering && path && (
          <Tooltip title={`Copy path: ${path}`}>
            <IconButton
              size="small"
              sx={{ ml: 0.25, p: 0.25 }}
              onClick={(e) => { e.stopPropagation(); onCopy(path); }}
            >
              <CopyIcon sx={{ fontSize: 12 }} />
            </IconButton>
          </Tooltip>
        )}
      </Box>

      {/* Children */}
      {open && (
        <Box component="span" sx={{ display: "block", ml: `${16}px` }}>
          {entries.map(([k, v], i) => {
            const childPath = path ? `${path}.${k}` : k;
            const keyHighlighted = searchTerm && k.toLowerCase().includes(searchTerm.toLowerCase());
            return (
              <Box
                component="span"
                key={k}
                sx={{
                  display: "block",
                  bgcolor: keyHighlighted ? "warning.light" : "transparent",
                  borderRadius: 0.5,
                }}
              >
                {!isArray && (
                  <span style={{ color: colours.key }}>"{k}"</span>
                )}
                {!isArray && <span style={{ color: colours.bracket }}>: </span>}
                <JsonNodeComponent
                  data={v}
                  path={childPath}
                  depth={depth + 1}
                  expanded={expanded}
                  searchTerm={searchTerm}
                  onCopy={onCopy}
                />
                {i < entries.length - 1 && <span style={{ color: colours.bracket }}>,</span>}
              </Box>
            );
          })}
          <span style={{ color: colours.bracket }}>{closeBracket}</span>
        </Box>
      )}
    </span>
  );
}

// ── Main Component ────────────────────────────────────────────────────────────

export default function JsonViewer({ data, title, filename = "dis-data" }: Props) {
  const [allExpanded, setAllExpanded] = useState(true);
  const [search, setSearch]           = useState("");
  const [copiedPath, setCopiedPath]   = useState<string | null>(null);

  const handleCopyPath = useCallback(async (path: string) => {
    await navigator.clipboard.writeText(path);
    setCopiedPath(path);
    setTimeout(() => setCopiedPath(null), 2000);
  }, []);

  const handleDownload = () => {
    const json = JSON.stringify(data, null, 2);
    const blob = new Blob([json], { type: "application/json" });
    const url  = URL.createObjectURL(blob);
    const a    = document.createElement("a");
    a.href = url; a.download = `${filename}.json`;
    document.body.appendChild(a); a.click();
    document.body.removeChild(a); URL.revokeObjectURL(url);
  };

  const nodeCount = useMemo(() => {
    try {
      return JSON.stringify(data).split(",").length;
    } catch {
      return 0;
    }
  }, [data]);

  return (
    <Box sx={{ height: "100%", display: "flex", flexDirection: "column" }}>
      {/* Toolbar */}
      <Box sx={{
        display: "flex", alignItems: "center", gap: 1,
        px: 2, py: 1, borderBottom: "1px solid", borderColor: "divider", flexWrap: "wrap",
      }}>
        {title && <Typography variant="subtitle2" sx={{ mr: 1 }}>{title}</Typography>}
        <Chip label={`~${nodeCount} values`} size="small" variant="outlined" />

        <Box sx={{ flex: 1 }} />

        {/* Search */}
        <TextField
          size="small"
          placeholder="Search keys/values…"
          value={search}
          onChange={e => setSearch(e.target.value)}
          InputProps={{
            startAdornment: (
              <InputAdornment position="start">
                <SearchIcon sx={{ fontSize: 16 }} />
              </InputAdornment>
            ),
          }}
          sx={{ width: 200, "& .MuiInputBase-input": { fontSize: 12 } }}
        />

        {/* Expand / Collapse all */}
        <Tooltip title="Expand all">
          <IconButton size="small" onClick={() => setAllExpanded(true)}>
            <ExpandIcon />
          </IconButton>
        </Tooltip>
        <Tooltip title="Collapse all">
          <IconButton size="small" onClick={() => setAllExpanded(false)}>
            <CollapseIcon />
          </IconButton>
        </Tooltip>

        {/* Download */}
        <Tooltip title="Download JSON">
          <IconButton size="small" onClick={handleDownload}>
            <DownloadIcon />
          </IconButton>
        </Tooltip>
      </Box>

      {/* Copied path feedback */}
      {copiedPath && (
        <Box sx={{ px: 2, py: 0.5, bgcolor: "success.dark", display: "flex", alignItems: "center", gap: 1 }}>
          <OkIcon sx={{ fontSize: 14, color: "white" }} />
          <Typography variant="caption" color="white">
            Copied: {copiedPath}
          </Typography>
        </Box>
      )}

      {/* Tree */}
      <Box
        sx={{
          flex: 1, overflowY: "auto", p: 2,
          fontFamily: "monospace", fontSize: 13, lineHeight: 1.7,
          bgcolor: "background.paper",
        }}
      >
        <JsonNodeComponent
          data={data}
          path=""
          depth={0}
          expanded={allExpanded}
          searchTerm={search}
          onCopy={handleCopyPath}
        />
      </Box>
    </Box>
  );
}
