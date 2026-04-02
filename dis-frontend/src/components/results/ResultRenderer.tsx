/**
 * ResultRenderer — smart view router for QueryResult data.
 *
 * Decision logic:
 *  1. toolUsed = get_objects/get_relations → GraphViewer tab available
 *  2. Any column named *json* or containing JSON values → JsonViewer tab
 *  3. Numeric columns present → ChartViewer tab
 *  4. Default → TableViewer
 *
 * A tab bar lets the user switch between applicable views.
 */
import { useState } from "react";
import {
  Box, Chip, Tab, Tabs, Typography,
} from "@mui/material";
import {
  TableChart  as TableIcon,
  DataObject  as JsonIcon,
  BarChart    as ChartIcon,
  AccountTree as GraphIcon,
} from "@mui/icons-material";
import type { QueryResult } from "@/types";
import TableViewer  from "./TableViewer";
import JsonViewer   from "./JsonViewer";
import ChartViewer  from "./ChartViewer";
import GraphViewer  from "./GraphViewer";

// ── View detection ────────────────────────────────────────────────────────────

type ViewId = "table" | "json" | "chart" | "graph";

interface ViewDef {
  id:    ViewId;
  label: string;
  icon:  React.ReactNode;
}

function detectAvailableViews(result: QueryResult): ViewId[] {
  const views: ViewId[] = ["table"];

  // Chart: at least one numeric-looking column
  const hasNumeric = result.columns.some(col =>
    result.rows.slice(0, 10).some(row => {
      const v = row[col];
      return typeof v === "number" || (!isNaN(Number(v)) && v !== null && v !== "" && v !== undefined);
    })
  );
  if (hasNumeric && result.rows.length > 0) views.push("chart");

  // JSON: tool is schema browser, or any column name contains 'json'/'object'/'payload'/'data'
  const hasJsonTool = ["get_objects", "get_attributes", "get_relations", "schema_browser"]
    .includes(result.toolUsed ?? "");
  const hasJsonCol = result.columns.some(c =>
    c.toLowerCase().includes("json") ||
    c.toLowerCase().includes("payload") ||
    c.toLowerCase().includes("properties")
  );
  const hasJsonValues = result.rows.slice(0, 5).some(row =>
    result.columns.some(c => {
      const v = row[c];
      return typeof v === "object" && v !== null;
    })
  );
  if (hasJsonTool || hasJsonCol || hasJsonValues) views.push("json");

  // Graph: result is from get_relations or has from_table/to_table columns
  const hasRelationCols = ["from_table", "to_table", "constraint_name"].every(c =>
    result.columns.map(x => x.toLowerCase()).includes(c)
  );
  if (hasRelationCols) views.push("graph");

  return views;
}

const VIEW_DEFS: Record<ViewId, ViewDef> = {
  table: { id: "table", label: "Table",  icon: <TableIcon sx={{ fontSize: 16 }} /> },
  chart: { id: "chart", label: "Chart",  icon: <ChartIcon sx={{ fontSize: 16 }} /> },
  json:  { id: "json",  label: "JSON",   icon: <JsonIcon  sx={{ fontSize: 16 }} /> },
  graph: { id: "graph", label: "Graph",  icon: <GraphIcon sx={{ fontSize: 16 }} /> },
};

// ── Empty & Error states ──────────────────────────────────────────────────────

function EmptyState() {
  return (
    <Box sx={{ p: 4, textAlign: "center", opacity: 0.5 }}>
      <TableIcon sx={{ fontSize: 40, color: "text.disabled", mb: 1 }} />
      <Typography color="text.secondary">No rows returned.</Typography>
    </Box>
  );
}

function ErrorState({ error }: { error: string }) {
  return (
    <Box sx={{ p: 3, m: 1, bgcolor: "error.dark", borderRadius: 1, opacity: 0.9 }}>
      <Typography variant="body2" color="white">⚠ {error}</Typography>
    </Box>
  );
}

// ── Main Component ────────────────────────────────────────────────────────────

interface Props {
  result: QueryResult;
}

export default function ResultRenderer({ result }: Props) {
  const availableViews = detectAvailableViews(result);
  const [activeView, setActiveView] = useState<ViewId>(availableViews[0] ?? "table");

  // Ensure activeView is still valid after result change
  const currentView = availableViews.includes(activeView) ? activeView : (availableViews[0] ?? "table");

  if (result.status === "FAILED" && result.error) {
    return <ErrorState error={result.error} />;
  }

  if (result.rows.length === 0 && result.status !== "FAILED") {
    return (
      <Box>
        <EmptyState />
        {result.rawSql && (
          <Box sx={{ px: 2, pb: 2 }}>
            <Typography variant="caption" color="text.secondary">SQL:</Typography>
            <Box sx={{ mt: 0.5, p: 1, bgcolor: "action.hover", borderRadius: 1, fontFamily: "monospace", fontSize: 12 }}>
              {result.rawSql}
            </Box>
          </Box>
        )}
      </Box>
    );
  }

  // Build graph data when in graph view
  const graphObjects = currentView === "graph"
    ? result.rows.map(row => ({
        name:       String(row["from_table"] ?? row["object_name"] ?? ""),
        type:       String(row["object_type"] ?? "TABLE"),
        schema:     String(row["schema_name"] ?? ""),
        remarks:    null,
        properties: {},
      }))
    : [];

  const graphRelations = currentView === "graph"
    ? result.rows.map(row => ({
        constraintName: String(row["constraint_name"] ?? ""),
        fromTable:      String(row["from_table"] ?? ""),
        fromColumn:     String(row["from_column"] ?? ""),
        toTable:        String(row["to_table"] ?? ""),
        toColumn:       String(row["to_column"] ?? ""),
        relationType:   (row["relation_type"] as "FK" | "PK" | "UK") ?? "FK",
        isForeignKey:   () => row["relation_type"] === "FK" || row["relation_type"] === "FOREIGN KEY",
        isPrimaryKey:   () => row["relation_type"] === "PK" || row["relation_type"] === "PRIMARY KEY",
        isUniqueKey:    () => row["relation_type"] === "UK" || row["relation_type"] === "UNIQUE",
      }))
    : [];

  return (
    <Box sx={{ display: "flex", flexDirection: "column", height: "100%" }}>
      {/* View tabs (only shown when > 1 view is available) */}
      {availableViews.length > 1 && (
        <Box sx={{
          display: "flex", alignItems: "center",
          borderBottom: "1px solid", borderColor: "divider",
          px: 2, pt: 0.5,
        }}>
          <Tabs
            value={currentView}
            onChange={(_, v: ViewId) => setActiveView(v)}
            sx={{ minHeight: 36, "& .MuiTab-root": { minHeight: 36, fontSize: 12, py: 0 } }}
          >
            {availableViews.map(v => (
              <Tab
                key={v}
                value={v}
                label={
                  <Box sx={{ display: "flex", alignItems: "center", gap: 0.5 }}>
                    {VIEW_DEFS[v].icon}
                    {VIEW_DEFS[v].label}
                  </Box>
                }
              />
            ))}
          </Tabs>

          <Box sx={{ flex: 1 }} />

          {/* Row count chip */}
          <Chip
            label={`${result.rows.length} row${result.rows.length !== 1 ? "s" : ""}${result.truncated ? " (truncated)" : ""}`}
            size="small"
            color={result.truncated ? "warning" : "default"}
            variant="outlined"
            sx={{ fontSize: 11, height: 22, mr: 1 }}
          />

          {/* Execution time */}
          {result.executionTimeMs > 0 && (
            <Chip
              label={`${result.executionTimeMs}ms`}
              size="small"
              variant="outlined"
              sx={{ fontSize: 11, height: 22 }}
            />
          )}
        </Box>
      )}

      {/* View content */}
      <Box sx={{ flex: 1, overflow: "hidden", minHeight: 0 }}>
        {currentView === "table" && <TableViewer result={result} />}
        {currentView === "chart" && <ChartViewer result={result} />}
        {currentView === "json"  && (
          <JsonViewer
            data={result.rows.length === 1 ? result.rows[0] : result.rows}
            title={`${result.toolUsed ?? "Query"} result`}
          />
        )}
        {currentView === "graph" && (
          <GraphViewer
            objects={graphObjects}
            relations={graphRelations as Parameters<typeof GraphViewer>[0]["relations"]}
          />
        )}
      </Box>
    </Box>
  );
}
