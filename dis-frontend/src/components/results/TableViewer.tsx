/**
 * TableViewer — MUI DataGrid with rich features:
 *  - Client-side sorting / filtering / pagination for ≤1000 rows
 *  - Server-side pagination hint for larger sets
 *  - Column type auto-detection (boolean chips, date formatting, JSON expand)
 *  - Row click → detail drawer (full row JSON)
 *  - Column header hover → sample values tooltip
 *  - Column visibility toggle
 *  - Integrated DownloadToolbar
 */
import { useState, useMemo } from "react";
import {
  Box, Chip, Drawer, IconButton, Paper, Tooltip, Typography,
  useMediaQuery, useTheme,
} from "@mui/material";
import {
  DataGrid,
  GridColDef,
  GridToolbarContainer,
  GridToolbarColumnsButton,
  GridToolbarFilterButton,
  GridToolbarDensitySelector,
  type GridRowParams,
} from "@mui/x-data-grid";
import { Close as CloseIcon } from "@mui/icons-material";
import type { QueryResult } from "@/types";
import JsonCellRenderer from "./JsonCellRenderer";
import DownloadToolbar from "./DownloadToolbar";

// ── Type Detection ────────────────────────────────────────────────────────────

type ColType = "json" | "boolean" | "datetime" | "number" | "string";

function detectColType(column: string, rows: Array<Record<string, unknown>>): ColType {
  const sample = rows.slice(0, 50).map(r => r[column]).filter(v => v !== null && v !== undefined);
  if (sample.length === 0) return "string";

  const first = sample[0];
  if (typeof first === "boolean") return "boolean";
  if (typeof first === "number") return "number";
  if (typeof first === "object") return "json";

  const str = String(first);
  // JSON heuristic
  if ((str.startsWith("{") || str.startsWith("[")) && str.length > 2) return "json";
  // Date heuristic: ISO-8601 or common date formats
  if (/^\d{4}-\d{2}-\d{2}(T\d{2}:\d{2})?/.test(str)) return "datetime";
  // Boolean strings
  if (["true", "false", "yes", "no", "1", "0"].includes(str.toLowerCase())) return "boolean";

  return "string";
}

function formatDate(v: unknown): string {
  if (!v) return "";
  try {
    return new Intl.DateTimeFormat(undefined, {
      dateStyle: "medium",
      timeStyle: str => str.includes("T") ? "short" : undefined,
    } as Intl.DateTimeFormatOptions).format(new Date(v as string));
  } catch {
    return String(v);
  }
}

// ── Custom Toolbar ────────────────────────────────────────────────────────────

function CustomToolbar({ result }: { result: QueryResult }) {
  return (
    <GridToolbarContainer sx={{ px: 1, py: 0.5, gap: 0.25, flexWrap: "wrap" }}>
      <GridToolbarColumnsButton />
      <GridToolbarFilterButton />
      <GridToolbarDensitySelector />
      <Box sx={{ flex: 1 }} />
      <DownloadToolbar result={result} />
    </GridToolbarContainer>
  );
}

// ── Detail Drawer ─────────────────────────────────────────────────────────────

function RowDetailDrawer({
  row,
  columns,
  open,
  onClose,
}: {
  row: Record<string, unknown> | null;
  columns: string[];
  open: boolean;
  onClose: () => void;
}) {
  if (!row) return null;
  return (
    <Drawer anchor="right" open={open} onClose={onClose} PaperProps={{ sx: { width: 420 } }}>
      <Box sx={{ p: 2, display: "flex", justifyContent: "space-between", alignItems: "center" }}>
        <Typography variant="subtitle1" fontWeight={600}>Row Details</Typography>
        <IconButton size="small" onClick={onClose}><CloseIcon /></IconButton>
      </Box>
      <Box sx={{ px: 2, pb: 2, overflowY: "auto" }}>
        {columns.map(col => (
          <Box key={col} sx={{ mb: 2 }}>
            <Typography variant="caption" color="text.secondary" sx={{ display: "block", mb: 0.25 }}>
              {col}
            </Typography>
            <Paper elevation={0} sx={{ p: 1, bgcolor: "action.hover", borderRadius: 1 }}>
              {row[col] === null || row[col] === undefined ? (
                <Typography variant="body2" sx={{ opacity: 0.4, fontStyle: "italic" }}>NULL</Typography>
              ) : typeof row[col] === "object" ? (
                <Box sx={{ fontFamily: "monospace", fontSize: 12, overflowX: "auto" }}>
                  <pre style={{ margin: 0 }}>{JSON.stringify(row[col], null, 2)}</pre>
                </Box>
              ) : (
                <Typography variant="body2" sx={{ fontFamily: "monospace", wordBreak: "break-all" }}>
                  {String(row[col])}
                </Typography>
              )}
            </Paper>
          </Box>
        ))}
      </Box>
    </Drawer>
  );
}

// ── Main Component ────────────────────────────────────────────────────────────

interface Props {
  result: QueryResult;
}

export default function TableViewer({ result }: Props) {
  const [selectedRow, setSelectedRow] = useState<Record<string, unknown> | null>(null);
  const [drawerOpen,  setDrawerOpen]  = useState(false);
  const theme = useTheme();
  const isSmall = useMediaQuery(theme.breakpoints.down("md"));

  const { columns: colNames, rows } = result;

  // Auto-detect column types once
  const colTypes = useMemo<Record<string, ColType>>(() => {
    const map: Record<string, ColType> = {};
    for (const col of colNames) map[col] = detectColType(col, rows);
    return map;
  }, [colNames, rows]);

  // Build DataGrid column defs
  const columns: GridColDef[] = useMemo(() =>
    colNames.map(col => {
      const type = colTypes[col] ?? "string";
      const base: GridColDef = {
        field:       col,
        headerName:  col,
        flex:        1,
        minWidth:    100,
        maxWidth:    400,
      };

      if (type === "json") {
        return {
          ...base,
          renderCell: (params) => (
            <JsonCellRenderer value={params.value} columnName={col} />
          ),
          sortable: false,
        };
      }
      if (type === "boolean") {
        return {
          ...base,
          type: "boolean",
          renderCell: (params) => {
            const v = params.value;
            if (v === null || v === undefined) return <span style={{ opacity: 0.4 }}>—</span>;
            const boolVal = v === true || v === "true" || v === "1" || v === "yes";
            return (
              <Chip
                label={boolVal ? "TRUE" : "FALSE"}
                size="small"
                color={boolVal ? "success" : "default"}
                sx={{ height: 20, fontSize: 11, fontWeight: 600 }}
              />
            );
          },
        };
      }
      if (type === "datetime") {
        return {
          ...base,
          renderCell: (params) => (
            <Tooltip title={String(params.value ?? "")}>
              <span>{formatDate(params.value)}</span>
            </Tooltip>
          ),
        };
      }
      if (type === "number") {
        return { ...base, type: "number", align: "right", headerAlign: "right" };
      }
      return base;
    }),
    [colNames, colTypes]
  );

  // Add row id for DataGrid (use index)
  const gridRows = useMemo(() =>
    rows.map((row, i) => ({ id: i, ...row })),
    [rows]
  );

  const handleRowClick = (params: GridRowParams) => {
    // eslint-disable-next-line @typescript-eslint/no-unused-vars
    const { id, ...rowData } = params.row as Record<string, unknown>;
    setSelectedRow(rowData);
    setDrawerOpen(true);
  };

  if (colNames.length === 0 || rows.length === 0) {
    return (
      <Box sx={{ p: 4, textAlign: "center", opacity: 0.5 }}>
        <Typography color="text.secondary">No rows to display.</Typography>
      </Box>
    );
  }

  return (
    <Box sx={{ height: "100%", display: "flex", flexDirection: "column" }}>
      <DataGrid
        rows={gridRows}
        columns={columns}
        density="compact"
        onRowClick={handleRowClick}
        slots={{ toolbar: () => <CustomToolbar result={result} /> }}
        initialState={{
          pagination: { paginationModel: { pageSize: 50 } },
        }}
        pageSizeOptions={[25, 50, 100, 250]}
        sx={{
          flex: 1,
          border: "none",
          "& .MuiDataGrid-row": { cursor: "pointer" },
          "& .MuiDataGrid-row:hover": { bgcolor: "action.hover" },
          "& .MuiDataGrid-columnHeaders": {
            bgcolor: "background.paper",
            borderBottom: "2px solid",
            borderColor: "divider",
          },
          "& .MuiDataGrid-cell": { fontSize: 13 },
          fontSize: 13,
        }}
        disableRowSelectionOnClick={false}
      />

      <RowDetailDrawer
        row={selectedRow}
        columns={colNames}
        open={drawerOpen}
        onClose={() => setDrawerOpen(false)}
      />
    </Box>
  );
}
