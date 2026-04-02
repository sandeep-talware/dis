/**
 * SchemaPage — full-screen schema explorer.
 *
 * Layout:
 *  ┌──────────────────┬─────────────────────────────────────┐
 *  │  SchemaTree      │  AttributePanel  / GraphViewer      │
 *  │  (left, 280px)   │  (right, flex)                      │
 *  └──────────────────┴─────────────────────────────────────┘
 *
 * The right panel switches between:
 *  - AttributePanel when a table is selected
 *  - GraphViewer when "Show relations" is triggered
 */
import { useState } from "react";
import {
  Alert, Box, CircularProgress, Tab, Tabs, Typography,
} from "@mui/material";
import { AccountTree as GraphIcon, TableChart as TableIcon } from "@mui/icons-material";
import { useQuery } from "@tanstack/react-query";
import { useConnectionStore } from "@/store/connectionStore";
import { useSessionStore } from "@/store/sessionStore";
import SchemaTree from "@/components/schema/SchemaTree";
import AttributePanel from "@/components/schema/AttributePanel";
import GraphViewer from "@/components/results/GraphViewer";
import * as schemaApi from "@/api/schemaApi";
import * as queryApi from "@/api/queryApi";

type RightPanelTab = "attributes" | "graph";

export default function SchemaPage() {
  const activeConnectionId = useConnectionStore(s => s.activeConnectionId);
  const sessionId          = useSessionStore(s => s.sessionId);
  const addMessage         = useSessionStore(s => s.addMessage);

  const [selectedTable, setSelectedTable]   = useState<string | null>(null);
  const [selectedSchema, setSelectedSchema] = useState<string | undefined>();
  const [rightTab, setRightTab]             = useState<RightPanelTab>("attributes");

  // Load attributes for selected table
  const {
    data: columns = [],
    isLoading: columnsLoading,
    error: columnsError,
  } = useQuery({
    queryKey: ["attributes", activeConnectionId, selectedSchema, selectedTable],
    queryFn:  () => schemaApi.getAttributes(activeConnectionId!, selectedTable!, selectedSchema),
    enabled:  !!activeConnectionId && !!selectedTable,
    staleTime: 120_000,
  });

  // Load relations for graph view
  const {
    data: relations = [],
  } = useQuery({
    queryKey: ["relations", activeConnectionId, selectedSchema, selectedTable],
    queryFn:  () => schemaApi.getRelations(activeConnectionId!, selectedTable!, selectedSchema),
    enabled:  !!activeConnectionId && !!selectedTable && rightTab === "graph",
    staleTime: 120_000,
  });

  // Load all objects for graph (all tables in schema)
  const { data: allObjects = [] } = useQuery({
    queryKey: ["objects", activeConnectionId, selectedSchema],
    queryFn:  () => schemaApi.listObjects(activeConnectionId!, selectedSchema),
    enabled:  !!activeConnectionId && rightTab === "graph",
    staleTime: 120_000,
  });

  // Send a query from the schema explorer to the chat
  const handleQueryTable = (tableName: string, schema?: string) => {
    const query = `Show me the first 20 rows of ${schema ? `${schema}.` : ""}${tableName}`;
    addMessage({ role: "user", content: query, timestamp: new Date().toISOString() });
    queryApi.executeQuery(sessionId, query, activeConnectionId ?? undefined)
      .then(result => {
        addMessage({
          role: "assistant",
          content: result.explanation ?? "Done.",
          timestamp: new Date().toISOString(),
          result,
        });
      })
      .catch(() => {});
  };

  if (!activeConnectionId) {
    return (
      <Box sx={{ p: 4, textAlign: "center", opacity: 0.5 }}>
        <Typography color="text.secondary">
          Select and activate a database connection to explore its schema.
        </Typography>
      </Box>
    );
  }

  return (
    <Box sx={{ display: "flex", height: "100%", overflow: "hidden" }}>
      {/* Left: Schema tree */}
      <Box sx={{
        width: 280, flexShrink: 0, borderRight: "1px solid",
        borderColor: "divider", overflowY: "auto",
      }}>
        <SchemaTree
          connectionId={activeConnectionId}
          onTableSelect={(table, schema) => {
            setSelectedTable(table);
            setSelectedSchema(schema);
            setRightTab("attributes");
          }}
          onQueryTable={handleQueryTable}
          onShowRelations={(table, schema) => {
            setSelectedTable(table);
            setSelectedSchema(schema);
            setRightTab("graph");
          }}
          onSampleData={(table, schema) => handleQueryTable(table, schema)}
        />
      </Box>

      {/* Right: attribute / graph panel */}
      <Box sx={{ flex: 1, display: "flex", flexDirection: "column", minWidth: 0 }}>
        {selectedTable ? (
          <>
            {/* Tab bar */}
            <Tabs
              value={rightTab}
              onChange={(_, v: RightPanelTab) => setRightTab(v)}
              sx={{ borderBottom: "1px solid", borderColor: "divider",
                minHeight: 40, "& .MuiTab-root": { minHeight: 40, fontSize: 12 } }}
            >
              <Tab
                value="attributes"
                label={<Box sx={{ display: "flex", alignItems: "center", gap: 0.5 }}><TableIcon sx={{ fontSize: 14 }} />Columns</Box>}
              />
              <Tab
                value="graph"
                label={<Box sx={{ display: "flex", alignItems: "center", gap: 0.5 }}><GraphIcon sx={{ fontSize: 14 }} />ER Graph</Box>}
              />
            </Tabs>

            {/* Panel content */}
            <Box sx={{ flex: 1, overflow: "hidden" }}>
              {columnsLoading ? (
                <Box sx={{ p: 3, display: "flex", justifyContent: "center" }}>
                  <CircularProgress size={24} />
                </Box>
              ) : columnsError ? (
                <Alert severity="error" sx={{ m: 2 }}>Failed to load column attributes.</Alert>
              ) : rightTab === "attributes" ? (
                <AttributePanel
                  tableName={selectedTable}
                  schemaName={selectedSchema}
                  columns={columns}
                  onFkClick={(refTable) => {
                    setSelectedTable(refTable);
                    setRightTab("attributes");
                  }}
                />
              ) : (
                <GraphViewer
                  objects={allObjects}
                  relations={relations}
                  onNodeClick={(name) => {
                    setSelectedTable(name);
                    setRightTab("attributes");
                  }}
                />
              )}
            </Box>
          </>
        ) : (
          <Box sx={{ flex: 1, display: "flex", alignItems: "center", justifyContent: "center", opacity: 0.4 }}>
            <Box sx={{ textAlign: "center" }}>
              <TableIcon sx={{ fontSize: 48, color: "text.disabled", mb: 1 }} />
              <Typography color="text.secondary">
                Click a table or view in the tree to explore its columns.
              </Typography>
            </Box>
          </Box>
        )}
      </Box>
    </Box>
  );
}
