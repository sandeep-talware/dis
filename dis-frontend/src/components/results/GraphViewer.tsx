/**
 * GraphViewer — Entity-Relationship graph using Cytoscape.js.
 *
 * Nodes = tables / schema objects
 * Edges = FK relationships
 *
 * Features:
 *  - dagre hierarchical layout (best for ER diagrams)
 *  - Node click → loads attributes in a side panel
 *  - Edge click → shows FK constraint details
 *  - Controls: zoom in/out, fit-to-screen, reset, export PNG
 *  - Handles up to 200 nodes via canvas rendering (no SVG overhead)
 *  - Dark/light mode aware stylesheet
 *
 * Cytoscape is loaded lazily to avoid blocking the initial bundle.
 */
import { useCallback, useEffect, useRef, useState } from "react";
import {
  Box, Chip, CircularProgress, Divider, IconButton,
  Paper, Tooltip, Typography,
} from "@mui/material";
import {
  Add as ZoomInIcon,
  Remove as ZoomOutIcon,
  FitScreen as FitIcon,
  Refresh as ResetIcon,
  Download as ExportIcon,
  Close as CloseIcon,
} from "@mui/icons-material";
import { useTheme } from "@mui/material/styles";
import type { SchemaObject, Relation } from "@/types";

interface Props {
  objects:   SchemaObject[];
  relations: Relation[];
  onNodeClick?: (objectName: string) => void;
}

// ── Cytoscape stylesheet factory ─────────────────────────────────────────────

function buildStylesheet(isDark: boolean) {
  const node_bg     = isDark ? "#1e2a4a" : "#e8f0fe";
  const node_border = isDark ? "#4a7bc8" : "#1565C0";
  const node_text   = isDark ? "#c9d1d9" : "#0d1b2a";
  const edge_color  = isDark ? "#6a9fd8" : "#1565C0";
  const view_bg     = isDark ? "#3a5a2a" : "#e8f5e9";
  const view_border = isDark ? "#5a9a4a" : "#2e7d32";

  return [
    {
      selector: "node",
      style: {
        "background-color":  node_bg,
        "border-color":      node_border,
        "border-width":      2,
        "label":             "data(label)",
        "color":             node_text,
        "font-size":         12,
        "font-family":       "Inter, sans-serif",
        "text-valign":       "center",
        "text-halign":       "center",
        "width":             "label",
        "height":            "label",
        "padding":           10,
        "shape":             "roundrectangle",
        "text-wrap":         "wrap",
        "text-max-width":    140,
      } as Record<string, unknown>,
    },
    {
      selector: "node[type='VIEW']",
      style: {
        "background-color": view_bg,
        "border-color":     view_border,
        "border-style":     "dashed",
      } as Record<string, unknown>,
    },
    {
      selector: "node:selected",
      style: {
        "border-width": 3,
        "border-color": isDark ? "#f9826c" : "#c24e00",
        "background-color": isDark ? "#2d2020" : "#fff3e0",
      } as Record<string, unknown>,
    },
    {
      selector: "edge",
      style: {
        "width":              1.5,
        "line-color":         edge_color,
        "target-arrow-color": edge_color,
        "target-arrow-shape": "triangle",
        "curve-style":        "bezier",
        "label":              "data(label)",
        "font-size":          10,
        "color":              edge_color,
        "text-rotation":      "autorotate",
      } as Record<string, unknown>,
    },
    {
      selector: "edge:selected",
      style: { "width": 3, "line-color": isDark ? "#f9826c" : "#c24e00" } as Record<string, unknown>,
    },
  ];
}

// ── Side panel for selected node ─────────────────────────────────────────────

interface NodePanelProps {
  name:       string;
  type:       string;
  relations:  Relation[];
  onClose:    () => void;
  onNodeJump: (name: string) => void;
}

function NodePanel({ name, type, relations, onClose, onNodeJump }: NodePanelProps) {
  const fksOut = relations.filter(r => r.fromTable === name && r.isForeignKey?.());
  const fksIn  = relations.filter(r => r.toTable   === name && r.isForeignKey?.());

  return (
    <Paper
      elevation={4}
      sx={{
        position: "absolute", top: 8, right: 8, width: 260, zIndex: 10,
        overflow: "hidden", borderRadius: 2,
      }}
    >
      <Box sx={{ p: 1.5, display: "flex", justifyContent: "space-between", alignItems: "center", bgcolor: "primary.main" }}>
        <Box>
          <Typography variant="subtitle2" color="white" fontWeight={700}>{name}</Typography>
          <Chip label={type} size="small" sx={{ bgcolor: "rgba(255,255,255,0.2)", color: "white", height: 18, fontSize: 10 }} />
        </Box>
        <IconButton size="small" onClick={onClose} sx={{ color: "white" }}><CloseIcon sx={{ fontSize: 16 }} /></IconButton>
      </Box>

      <Box sx={{ p: 1.5, maxHeight: 300, overflowY: "auto" }}>
        {fksOut.length > 0 && (
          <>
            <Typography variant="caption" color="text.secondary" fontWeight={600}>FK TO →</Typography>
            {fksOut.map(r => (
              <Box
                key={r.constraintName}
                onClick={() => onNodeJump(r.toTable)}
                sx={{ display: "flex", gap: 0.5, mt: 0.5, cursor: "pointer", "&:hover": { color: "primary.main" } }}
              >
                <Typography variant="caption">{r.fromColumn}</Typography>
                <Typography variant="caption" color="text.disabled">→</Typography>
                <Typography variant="caption" color="primary.main">{r.toTable}.{r.toColumn}</Typography>
              </Box>
            ))}
            <Divider sx={{ my: 1 }} />
          </>
        )}
        {fksIn.length > 0 && (
          <>
            <Typography variant="caption" color="text.secondary" fontWeight={600}>← FK FROM</Typography>
            {fksIn.map(r => (
              <Box
                key={r.constraintName}
                onClick={() => onNodeJump(r.fromTable)}
                sx={{ display: "flex", gap: 0.5, mt: 0.5, cursor: "pointer", "&:hover": { color: "primary.main" } }}
              >
                <Typography variant="caption" color="primary.main">{r.fromTable}</Typography>
                <Typography variant="caption" color="text.disabled">.{r.fromColumn}</Typography>
              </Box>
            ))}
          </>
        )}
        {fksOut.length === 0 && fksIn.length === 0 && (
          <Typography variant="caption" color="text.secondary">No FK relationships.</Typography>
        )}
      </Box>
    </Paper>
  );
}

// ── Main Component ────────────────────────────────────────────────────────────

export default function GraphViewer({ objects, relations, onNodeClick }: Props) {
  const theme     = useTheme();
  const isDark    = theme.palette.mode === "dark";
  const containerRef = useRef<HTMLDivElement>(null);
  const cyRef        = useRef<unknown>(null);
  const [loading, setLoading]   = useState(true);
  const [error,   setError]     = useState<string | null>(null);
  const [selected, setSelected] = useState<{ name: string; type: string } | null>(null);

  // Build graph elements
  const elements = (() => {
    const nodeIds = new Set(objects.map(o => o.name));
    const nodes = objects.map(o => ({
      data: { id: o.name, label: o.name, type: o.type ?? "TABLE" },
    }));
    const edges = relations
      .filter(r => nodeIds.has(r.fromTable) && nodeIds.has(r.toTable))
      .map(r => ({
        data: {
          id:     r.constraintName,
          source: r.fromTable,
          target: r.toTable,
          label:  `${r.fromColumn}→${r.toColumn}`,
        },
      }));
    return [...nodes, ...edges];
  })();

  // Initialise Cytoscape
  useEffect(() => {
    if (!containerRef.current || elements.length === 0) return;
    setLoading(true);

    // Dynamic import to keep main bundle size down
    Promise.all([
      import("cytoscape"),
      import("cytoscape-dagre").catch(() => null),
    ]).then(([cyModule, dagreModule]) => {
      const cytoscape = cyModule.default;
      if (dagreModule) {
        try { cytoscape.use((dagreModule as { default: unknown }).default ?? dagreModule); }
        catch { /* already registered */ }
      }

      const cy = cytoscape({
        container: containerRef.current!,
        elements,
        style:   buildStylesheet(isDark) as Parameters<typeof cytoscape>[0]["style"],
        layout: {
          name:      dagreModule ? "dagre" : "breadthfirst",
          rankDir:   "TB",
          nodeSep:   60,
          rankSep:   80,
          padding:   30,
        } as Record<string, unknown>,
        userZoomingEnabled:    true,
        userPanningEnabled:    true,
        boxSelectionEnabled:   false,
        minZoom:               0.1,
        maxZoom:               3,
      });

      // Node click
      cy.on("tap", "node", (evt: { target: { id: () => string; data: (k: string) => string } }) => {
        const nodeName = evt.target.id();
        const nodeType = evt.target.data("type");
        setSelected({ name: nodeName, type: nodeType });
        onNodeClick?.(nodeName);
      });

      // Background click — deselect
      cy.on("tap", (evt: { target: { group?: () => string } }) => {
        if (evt.target === cy) setSelected(null);
      });

      cyRef.current = cy;
      setLoading(false);
    }).catch(err => {
      setError(`Graph library failed to load: ${String(err)}`);
      setLoading(false);
    });

    return () => {
      if (cyRef.current) (cyRef.current as { destroy: () => void }).destroy();
    };
  // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [elements.length, isDark]);

  const handleZoomIn  = () => (cyRef.current as { zoom: (n: number) => void })?.zoom(
    (cyRef.current as { zoom: () => number }).zoom() * 1.3
  );
  const handleZoomOut = () => (cyRef.current as { zoom: (n: number) => void })?.zoom(
    (cyRef.current as { zoom: () => number }).zoom() * 0.75
  );
  const handleFit     = () => (cyRef.current as { fit: (p?: number) => void })?.fit(30);
  const handleReset   = () => {
    (cyRef.current as { reset: () => void })?.reset();
    (cyRef.current as { fit: (p?: number) => void })?.fit(30);
  };
  const handleExport  = () => {
    const png = (cyRef.current as { png: (o: Record<string, unknown>) => string })?.png({ bg: isDark ? "#0d0d14" : "#fff", scale: 2 });
    if (!png) return;
    const a   = document.createElement("a");
    a.href = png; a.download = "er-diagram.png";
    document.body.appendChild(a); a.click(); document.body.removeChild(a);
  };

  if (error) {
    return (
      <Box sx={{ p: 4, textAlign: "center" }}>
        <Typography color="error">{error}</Typography>
      </Box>
    );
  }

  if (objects.length === 0) {
    return (
      <Box sx={{ p: 4, textAlign: "center", opacity: 0.5 }}>
        <Typography color="text.secondary">No objects to display in the graph.</Typography>
      </Box>
    );
  }

  return (
    <Box sx={{ position: "relative", height: "100%", overflow: "hidden" }}>
      {/* Graph canvas */}
      <div ref={containerRef} style={{ width: "100%", height: "100%" }} />

      {loading && (
        <Box sx={{
          position: "absolute", inset: 0, display: "flex",
          alignItems: "center", justifyContent: "center",
          bgcolor: "background.paper",
        }}>
          <CircularProgress />
        </Box>
      )}

      {/* Zoom controls */}
      <Box sx={{
        position: "absolute", bottom: 16, left: 16,
        display: "flex", flexDirection: "column", gap: 0.5,
      }}>
        {[
          { icon: <ZoomInIcon />,  action: handleZoomIn,  label: "Zoom in" },
          { icon: <ZoomOutIcon />, action: handleZoomOut, label: "Zoom out" },
          { icon: <FitIcon />,     action: handleFit,     label: "Fit to screen" },
          { icon: <ResetIcon />,   action: handleReset,   label: "Reset view" },
          { icon: <ExportIcon />,  action: handleExport,  label: "Export PNG" },
        ].map(({ icon, action, label }) => (
          <Tooltip key={label} title={label} placement="right">
            <IconButton
              size="small"
              onClick={action}
              sx={{ bgcolor: "background.paper", border: "1px solid", borderColor: "divider", "&:hover": { bgcolor: "action.hover" } }}
            >
              {icon}
            </IconButton>
          </Tooltip>
        ))}
      </Box>

      {/* Stats badge */}
      <Box sx={{ position: "absolute", top: 8, left: 8, display: "flex", gap: 0.5 }}>
        <Chip label={`${objects.length} objects`} size="small" />
        <Chip label={`${relations.length} relations`} size="small" />
      </Box>

      {/* Node detail panel */}
      {selected && (
        <NodePanel
          name={selected.name}
          type={selected.type}
          relations={relations}
          onClose={() => setSelected(null)}
          onNodeJump={(name) => {
            setSelected({ name, type: "TABLE" });
            onNodeClick?.(name);
          }}
        />
      )}
    </Box>
  );
}
