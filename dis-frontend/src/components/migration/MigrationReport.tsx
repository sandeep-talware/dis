/**
 * MigrationReport — final summary panel shown after a migration job completes.
 *
 * Features:
 * - Summary counts (total / success / failed / rows / duration)
 * - Results table: table name | rows migrated | status | duration
 * - Error details accordion per failed table
 * - Download report as CSV button
 */
import {
  Accordion, AccordionDetails, AccordionSummary, Alert,
  Box, Button, Chip, CircularProgress, Divider,
  Paper, Table, TableBody, TableCell, TableContainer,
  TableHead, TableRow, Typography,
} from "@mui/material";
import {
  CheckCircle, ExpandMore, ErrorOutline,
  Download as DownloadIcon, Replay as RetryIcon,
} from "@mui/icons-material";
import { useQuery } from "@tanstack/react-query";
import * as migrationApi from "@/api/migrationApi";
import type { MigrationReport as MigrationReportType } from "@/types";

interface Props {
  jobId:    string;
  onRetry:  () => void;
}

function fmtMs(ms: number): string {
  if (ms < 1000) return `${ms}ms`;
  if (ms < 60_000) return `${(ms / 1000).toFixed(1)}s`;
  return `${(ms / 60_000).toFixed(1)}m`;
}

function downloadCsv(report: MigrationReportType) {
  const header = "Table,Rows Migrated,Status,Duration,Error\n";
  const rows   = report.tableResults.map(r =>
    [
      r.tableName,
      r.rowsMigrated,
      r.error ? "FAILED" : "SUCCESS",
      fmtMs(r.durationMs),
      (r.error ?? "").replace(/,/g, ";"),
    ].join(",")
  );
  const csv  = header + rows.join("\n");
  const blob = new Blob([csv], { type: "text/csv" });
  const url  = URL.createObjectURL(blob);
  const a    = document.createElement("a");
  a.href     = url;
  a.download = `migration-${report.jobId}-report.csv`;
  a.click();
  URL.revokeObjectURL(url);
}

export default function MigrationReport({ jobId, onRetry }: Props) {
  const { data: report, isLoading, error } = useQuery({
    queryKey:  ["migration-report", jobId],
    queryFn:   () => migrationApi.getReport(jobId),
    staleTime: Infinity,
    retry:     2,
  });

  if (isLoading) {
    return (
      <Box sx={{ display: "flex", justifyContent: "center", p: 6 }}>
        <CircularProgress />
      </Box>
    );
  }

  if (error || !report) {
    return (
      <Box sx={{ p: 3 }}>
        <Alert severity="error">Failed to load migration report. The job may still be in progress.</Alert>
      </Box>
    );
  }

  const succeeded = report.status === "COMPLETED";

  return (
    <Box sx={{ p: 3, overflowY: "auto", height: "100%", display: "flex", flexDirection: "column", gap: 3 }}>

      {/* Header */}
      <Box sx={{ display: "flex", alignItems: "center", justifyContent: "space-between", flexWrap: "wrap", gap: 1 }}>
        <Box sx={{ display: "flex", alignItems: "center", gap: 1.5 }}>
          {succeeded
            ? <CheckCircle sx={{ fontSize: 32, color: "success.main" }} />
            : <ErrorOutline sx={{ fontSize: 32, color: "error.main" }} />
          }
          <Box>
            <Typography variant="h5" fontWeight={700}>
              Migration {succeeded ? "Complete" : "Finished with Errors"}
            </Typography>
            <Typography variant="caption" color="text.secondary" sx={{ fontFamily: "monospace" }}>
              Job: {jobId}
            </Typography>
          </Box>
        </Box>
        <Box sx={{ display: "flex", gap: 1 }}>
          <Button
            variant="outlined"
            startIcon={<DownloadIcon />}
            size="small"
            onClick={() => downloadCsv(report)}
          >
            Download CSV
          </Button>
          <Button
            variant="outlined"
            startIcon={<RetryIcon />}
            size="small"
            onClick={onRetry}
          >
            New Migration
          </Button>
        </Box>
      </Box>

      {report.errorSummary && (
        <Alert severity="warning">{report.errorSummary}</Alert>
      )}

      {/* KPI row */}
      <Box sx={{ display: "flex", gap: 2, flexWrap: "wrap" }}>
        {[
          { label: "Total Tables",    value: report.totalTables },
          { label: "Succeeded",       value: report.successCount, color: "success.main" },
          { label: "Failed",          value: report.failedCount,  color: report.failedCount > 0 ? "error.main" : undefined },
          { label: "Rows Migrated",   value: report.totalRowsMigrated.toLocaleString() },
          { label: "Total Duration",  value: fmtMs(report.durationMs) },
        ].map(({ label, value, color }) => (
          <Paper
            key={label}
            variant="outlined"
            sx={{ px: 2.5, py: 1.5, flex: "1 1 120px", borderRadius: 2, textAlign: "center" }}
          >
            <Typography variant="h6" fontWeight={700} sx={{ color: color ?? "text.primary" }}>
              {value}
            </Typography>
            <Typography variant="caption" color="text.secondary">{label}</Typography>
          </Paper>
        ))}
      </Box>

      <Divider />

      {/* Results table */}
      <Box>
        <Typography variant="subtitle1" fontWeight={600} sx={{ mb: 1.5 }}>
          Table Results
        </Typography>
        <TableContainer component={Paper} variant="outlined" sx={{ borderRadius: 2 }}>
          <Table size="small">
            <TableHead>
              <TableRow sx={{ "& th": { fontWeight: 700, fontSize: 13 } }}>
                <TableCell>Table</TableCell>
                <TableCell align="right">Rows Migrated</TableCell>
                <TableCell align="center">Status</TableCell>
                <TableCell align="right">Duration</TableCell>
                <TableCell>Target Table</TableCell>
              </TableRow>
            </TableHead>
            <TableBody>
              {report.tableResults.map(r => (
                <TableRow key={r.tableName} hover sx={{ "&:last-child td": { border: 0 } }}>
                  <TableCell>
                    <Typography variant="body2" sx={{ fontFamily: "monospace" }}>
                      {r.tableName}
                    </Typography>
                  </TableCell>
                  <TableCell align="right">
                    <Typography variant="body2" fontWeight={r.rowsMigrated > 0 ? 600 : 400}>
                      {r.rowsMigrated.toLocaleString()}
                    </Typography>
                  </TableCell>
                  <TableCell align="center">
                    <Chip
                      label={r.error ? "FAILED" : "SUCCESS"}
                      color={r.error ? "error" : "success"}
                      size="small"
                      sx={{ fontSize: 11 }}
                    />
                  </TableCell>
                  <TableCell align="right">
                    <Typography variant="body2" color="text.secondary">
                      {fmtMs(r.durationMs)}
                    </Typography>
                  </TableCell>
                  <TableCell>
                    <Typography variant="body2" color="text.secondary" sx={{ fontFamily: "monospace" }}>
                      {r.targetTableName}
                    </Typography>
                  </TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
        </TableContainer>
      </Box>

      {/* Error accordions */}
      {report.tableResults.some(r => r.error) && (
        <Box>
          <Typography variant="subtitle1" fontWeight={600} sx={{ mb: 1 }}>
            Error Details
          </Typography>
          {report.tableResults.filter(r => r.error).map(r => (
            <Accordion
              key={r.tableName}
              disableGutters
              elevation={0}
              sx={{ border: "1px solid", borderColor: "error.dark", borderRadius: 1, mb: 1, overflow: "hidden" }}
            >
              <AccordionSummary expandIcon={<ExpandMore />} sx={{ bgcolor: "error.dark", color: "error.contrastText", minHeight: 40, "& .MuiAccordionSummary-content": { my: 0.5 } }}>
                <Typography variant="body2" fontWeight={600} sx={{ fontFamily: "monospace" }}>
                  {r.tableName}
                </Typography>
              </AccordionSummary>
              <AccordionDetails sx={{ bgcolor: "background.default", p: 1.5 }}>
                <Typography variant="body2" sx={{ fontFamily: "monospace", whiteSpace: "pre-wrap", fontSize: 12 }}>
                  {r.error}
                </Typography>
                {r.warnings?.length > 0 && (
                  <Box sx={{ mt: 1 }}>
                    <Typography variant="caption" fontWeight={600} color="warning.main">Warnings:</Typography>
                    {r.warnings.map((w, i) => (
                      <Typography key={i} variant="caption" display="block" sx={{ fontFamily: "monospace", color: "warning.main" }}>
                        • {w}
                      </Typography>
                    ))}
                  </Box>
                )}
              </AccordionDetails>
            </Accordion>
          ))}
        </Box>
      )}

      {/* Global warnings */}
      {report.warnings?.length > 0 && (
        <Alert severity="warning">
          <Typography variant="body2" fontWeight={600}>Warnings ({report.warnings.length})</Typography>
          {report.warnings.map((w, i) => (
            <Typography key={i} variant="caption" display="block">• {w}</Typography>
          ))}
        </Alert>
      )}
    </Box>
  );
}
