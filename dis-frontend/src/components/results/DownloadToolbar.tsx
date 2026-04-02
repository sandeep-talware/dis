/**
 * DownloadToolbar — export buttons for query results.
 *
 * Provides:
 *  - Download CSV  (uses file-saver)
 *  - Download JSON (uses file-saver)
 *  - Copy SQL      (copies rawSql to clipboard)
 */
import { useState } from "react";
import {
  Box, Button, Snackbar, Tooltip,
} from "@mui/material";
import {
  FileDownload as CsvIcon,
  DataObject as JsonIcon,
  ContentCopy as CopyIcon,
  CheckCircle as OkIcon,
} from "@mui/icons-material";
import type { QueryResult } from "@/types";

interface Props {
  result:   QueryResult;
  filename?: string;
}

// ── Helpers ──────────────────────────────────────────────────────────────────

function rowsToCsv(columns: string[], rows: Array<Record<string, unknown>>): string {
  const escape = (v: unknown): string => {
    if (v === null || v === undefined) return "";
    const s = typeof v === "object" ? JSON.stringify(v) : String(v);
    // Wrap in quotes if contains comma, newline, or double-quote
    if (s.includes(",") || s.includes("\n") || s.includes('"')) {
      return `"${s.replace(/"/g, '""')}"`;
    }
    return s;
  };
  const header = columns.map(escape).join(",");
  const body   = rows.map(row => columns.map(c => escape(row[c])).join(",")).join("\n");
  return header + "\n" + body;
}

function downloadFile(content: string, filename: string, mimeType: string): void {
  const blob = new Blob([content], { type: mimeType });
  const url  = URL.createObjectURL(blob);
  const a    = document.createElement("a");
  a.href     = url;
  a.download = filename;
  document.body.appendChild(a);
  a.click();
  document.body.removeChild(a);
  URL.revokeObjectURL(url);
}

// ── Component ─────────────────────────────────────────────────────────────────

export default function DownloadToolbar({ result, filename = "dis-result" }: Props) {
  const [copied, setCopied] = useState(false);

  const handleCsvDownload = () => {
    const csv = rowsToCsv(result.columns, result.rows);
    downloadFile(csv, `${filename}.csv`, "text/csv;charset=utf-8;");
  };

  const handleJsonDownload = () => {
    const json = JSON.stringify({ columns: result.columns, rows: result.rows }, null, 2);
    downloadFile(json, `${filename}.json`, "application/json");
  };

  const handleCopySql = async () => {
    if (!result.rawSql) return;
    await navigator.clipboard.writeText(result.rawSql);
    setCopied(true);
  };

  return (
    <Box sx={{ display: "flex", gap: 0.75, alignItems: "center" }}>
      <Tooltip title="Download as CSV">
        <Button
          size="small"
          variant="outlined"
          startIcon={<CsvIcon sx={{ fontSize: 16 }} />}
          onClick={handleCsvDownload}
          disabled={result.rows.length === 0}
          sx={{ fontSize: 12, py: 0.4, px: 1 }}
        >
          CSV
        </Button>
      </Tooltip>

      <Tooltip title="Download as JSON">
        <Button
          size="small"
          variant="outlined"
          startIcon={<JsonIcon sx={{ fontSize: 16 }} />}
          onClick={handleJsonDownload}
          disabled={result.rows.length === 0}
          sx={{ fontSize: 12, py: 0.4, px: 1 }}
        >
          JSON
        </Button>
      </Tooltip>

      {result.rawSql && (
        <Tooltip title={copied ? "Copied!" : "Copy SQL to clipboard"}>
          <Button
            size="small"
            variant="outlined"
            startIcon={copied
              ? <OkIcon sx={{ fontSize: 16, color: "success.main" }} />
              : <CopyIcon sx={{ fontSize: 16 }} />}
            onClick={handleCopySql}
            color={copied ? "success" : "inherit"}
            sx={{ fontSize: 12, py: 0.4, px: 1 }}
          >
            SQL
          </Button>
        </Tooltip>
      )}

      <Snackbar
        open={copied}
        autoHideDuration={2000}
        onClose={() => setCopied(false)}
        message="SQL copied to clipboard"
        anchorOrigin={{ vertical: "bottom", horizontal: "center" }}
      />
    </Box>
  );
}
