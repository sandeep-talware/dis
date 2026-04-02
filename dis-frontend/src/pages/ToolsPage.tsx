/**
 * ToolsPage — developer tool explorer.
 *
 * Features:
 * - List all registered tools (React Query + toolApi)
 * - Each tool: name, description (with category chip), parameter schema form
 * - "Test Tool" expands an inline form, calls POST /api/tools/execute
 * - Shows raw JSON result with syntax highlighting via monospace box
 */
import { useState } from "react";
import {
  Alert, Box, Button, Card, CardContent, CardHeader,
  Chip, CircularProgress, Collapse, Divider,
  Grid, IconButton, TextField, Tooltip, Typography,
} from "@mui/material";
import {
  Build as ToolIcon,
  ExpandMore as ExpandIcon,
  ExpandLess as CollapseIcon,
  PlayArrow as RunIcon,
  Refresh as RefreshIcon,
} from "@mui/icons-material";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import * as toolApi from "@/api/toolApi";
import { useSessionStore } from "@/store/sessionStore";
import { useConnectionStore } from "@/store/connectionStore";
import type { Tool, ToolParameter } from "@/types";

const CATEGORY_COLORS: Record<string, "primary" | "secondary" | "success" | "warning" | "info" | "default"> = {
  QUERY:     "primary",
  SCHEMA:    "info",
  ANALYSIS:  "secondary",
  HISTORY:   "default",
  MIGRATION: "warning",
};

/** Simple inline JSON form for tool parameters */
function ParamForm({
  params,
  values,
  onChange,
}: {
  params:   ToolParameter[];
  values:   Record<string, string>;
  onChange: (key: string, val: string) => void;
}) {
  if (!params.length) return (
    <Typography variant="caption" color="text.secondary">(no parameters)</Typography>
  );
  return (
    <Box sx={{ display: "flex", flexDirection: "column", gap: 1.5 }}>
      {params.map(p => (
        <TextField
          key={p.name}
          label={p.name}
          size="small"
          fullWidth
          value={values[p.name] ?? ""}
          onChange={e => onChange(p.name, e.target.value)}
          helperText={`${p.type} — ${p.description}`}
          placeholder={p.defaultValue !== null ? String(p.defaultValue) : undefined}
        />
      ))}
    </Box>
  );
}

function ToolCard({ tool }: { tool: Tool }) {
  const sessionId    = useSessionStore(s => s.sessionId);
  const activeConnId = useConnectionStore(s => s.activeConnectionId);

  const [expanded, setExpanded] = useState(false);
  const [reqValues, setReqValues] = useState<Record<string, string>>({});
  const [optValues, setOptValues] = useState<Record<string, string>>({});

  const executeMutation = useMutation({
    mutationFn: () => {
      const params: Record<string, unknown> = {};
      [...tool.schema.required, ...tool.schema.optional].forEach(p => {
        const v = reqValues[p.name] ?? optValues[p.name];
        if (v !== undefined && v !== "") {
          params[p.name] = p.type === "number" ? Number(v) : v === "true" ? true : v === "false" ? false : v;
        }
      });
      return toolApi.executeTool(tool.name, sessionId, params, activeConnId ?? undefined);
    },
  });

  return (
    <Card
      elevation={0}
      sx={{
        border:       "1px solid",
        borderColor:  "divider",
        borderRadius: 2,
        transition:   "border-color 0.15s ease",
        "&:hover":    { borderColor: "primary.main" },
      }}
    >
      <CardHeader
        avatar={
          <Box
            sx={{
              width: 36, height: 36, borderRadius: "50%",
              bgcolor: "primary.main" + "22",
              display: "flex", alignItems: "center", justifyContent: "center",
            }}
          >
            <ToolIcon sx={{ fontSize: 18, color: "primary.main" }} />
          </Box>
        }
        title={
          <Box sx={{ display: "flex", alignItems: "center", gap: 1 }}>
            <Typography variant="body1" fontWeight={700} sx={{ fontFamily: "monospace" }}>
              {tool.name}
            </Typography>
            <Chip
              label={tool.isBuiltIn ? "Built-in" : "Plugin"}
              size="small"
              variant="outlined"
              sx={{ fontSize: 10, height: 18 }}
            />
          </Box>
        }
        subheader={
          <Typography variant="caption" color="text.secondary">
            {tool.description}
          </Typography>
        }
        action={
          <Tooltip title={expanded ? "Collapse" : "Test Tool"}>
            <IconButton size="small" onClick={() => setExpanded(v => !v)}>
              {expanded ? <CollapseIcon /> : <ExpandIcon />}
            </IconButton>
          </Tooltip>
        }
      />

      <Collapse in={expanded} unmountOnExit>
        <Divider />
        <CardContent>
          {/* Required params */}
          {tool.schema.required.length > 0 && (
            <Box sx={{ mb: 2 }}>
              <Typography variant="caption" fontWeight={700} color="text.secondary"
                sx={{ textTransform: "uppercase", letterSpacing: 0.5, mb: 1, display: "block" }}>
                Required Parameters
              </Typography>
              <ParamForm
                params={tool.schema.required}
                values={reqValues}
                onChange={(k, v) => setReqValues(prev => ({ ...prev, [k]: v }))}
              />
            </Box>
          )}

          {/* Optional params */}
          {tool.schema.optional.length > 0 && (
            <Box sx={{ mb: 2 }}>
              <Typography variant="caption" fontWeight={700} color="text.secondary"
                sx={{ textTransform: "uppercase", letterSpacing: 0.5, mb: 1, display: "block" }}>
                Optional Parameters
              </Typography>
              <ParamForm
                params={tool.schema.optional}
                values={optValues}
                onChange={(k, v) => setOptValues(prev => ({ ...prev, [k]: v }))}
              />
            </Box>
          )}

          {/* Example */}
          {tool.schema.exampleJson && (
            <Box sx={{ mb: 2 }}>
              <Typography variant="caption" fontWeight={700} color="text.secondary"
                sx={{ textTransform: "uppercase", letterSpacing: 0.5, mb: 0.5, display: "block" }}>
                Example Input
              </Typography>
              <Box sx={{
                bgcolor: "background.default", border: "1px solid", borderColor: "divider",
                borderRadius: 1, p: 1.5, fontFamily: "monospace", fontSize: 12, overflowX: "auto",
              }}>
                {tool.schema.exampleJson}
              </Box>
            </Box>
          )}

          {/* Execute button */}
          <Button
            variant="contained"
            size="small"
            startIcon={executeMutation.isPending ? <CircularProgress size={14} color="inherit" /> : <RunIcon />}
            disabled={executeMutation.isPending}
            onClick={() => executeMutation.mutate()}
            sx={{ mb: 1.5 }}
          >
            Execute Tool
          </Button>

          {/* Result */}
          {executeMutation.isSuccess && (
            <Box>
              <Typography variant="caption" fontWeight={700} color="success.main"
                sx={{ textTransform: "uppercase", letterSpacing: 0.5, mb: 0.5, display: "block" }}>
                Result
              </Typography>
              <Box sx={{
                bgcolor: "background.default", border: "1px solid", borderColor: "divider",
                borderRadius: 1, p: 1.5, fontFamily: "monospace", fontSize: 12,
                overflowX: "auto", maxHeight: 300, overflowY: "auto",
                whiteSpace: "pre",
              }}>
                {JSON.stringify(executeMutation.data, null, 2)}
              </Box>
            </Box>
          )}

          {executeMutation.isError && (
            <Alert severity="error" sx={{ mt: 1 }}>
              {(executeMutation.error as { message?: string })?.message ?? "Execution failed."}
            </Alert>
          )}
        </CardContent>
      </Collapse>
    </Card>
  );
}

export default function ToolsPage() {
  const qc = useQueryClient();

  const { data: tools = [], isLoading, error } = useQuery({
    queryKey:  ["tools"],
    queryFn:   toolApi.listTools,
    staleTime: 120_000,
  });

  const byCategory = tools.reduce<Record<string, Tool[]>>((acc, t) => {
    const cat = (t as Tool & { category?: string }).category ?? "OTHER";
    (acc[cat] ??= []).push(t);
    return acc;
  }, {});

  return (
    <Box sx={{ display: "flex", flexDirection: "column", height: "100%", overflow: "hidden" }}>

      {/* Header */}
      <Box
        sx={{
          display: "flex", alignItems: "center", justifyContent: "space-between",
          px: 3, py: 1.5, borderBottom: "1px solid", borderColor: "divider", flexShrink: 0,
        }}
      >
        <Box sx={{ display: "flex", alignItems: "center", gap: 1.5 }}>
          <ToolIcon sx={{ color: "primary.main" }} />
          <Box>
            <Typography variant="h6" fontWeight={700}>Tool Registry</Typography>
            <Typography variant="caption" color="text.secondary">
              {tools.length} registered tool{tools.length !== 1 ? "s" : ""}
            </Typography>
          </Box>
        </Box>
        <Tooltip title="Refresh tool list">
          <IconButton size="small" onClick={() => qc.invalidateQueries({ queryKey: ["tools"] })}>
            <RefreshIcon />
          </IconButton>
        </Tooltip>
      </Box>

      <Box sx={{ flex: 1, overflowY: "auto", p: 3 }}>

        {isLoading && (
          <Box sx={{ display: "flex", justifyContent: "center", pt: 6 }}>
            <CircularProgress />
          </Box>
        )}

        {!isLoading && error && (
          <Alert severity="error">Could not load tools. Is the backend running?</Alert>
        )}

        {!isLoading && tools.length === 0 && !error && (
          <Box sx={{ textAlign: "center", pt: 8, opacity: 0.5 }}>
            <ToolIcon sx={{ fontSize: 56, color: "text.disabled", mb: 1 }} />
            <Typography variant="h6" color="text.secondary">No tools registered.</Typography>
          </Box>
        )}

        {Object.entries(byCategory).map(([cat, catTools]) => (
          <Box key={cat} sx={{ mb: 4 }}>
            <Box sx={{ display: "flex", alignItems: "center", gap: 1, mb: 2 }}>
              <Chip
                label={cat}
                color={CATEGORY_COLORS[cat] ?? "default"}
                size="small"
                sx={{ fontWeight: 700, letterSpacing: 0.5 }}
              />
              <Typography variant="caption" color="text.secondary">
                {catTools.length} tool{catTools.length !== 1 ? "s" : ""}
              </Typography>
            </Box>
            <Grid container spacing={2}>
              {catTools.map(tool => (
                <Grid item key={tool.name} xs={12} md={6} xl={4}>
                  <ToolCard tool={tool} />
                </Grid>
              ))}
            </Grid>
          </Box>
        ))}
      </Box>
    </Box>
  );
}
