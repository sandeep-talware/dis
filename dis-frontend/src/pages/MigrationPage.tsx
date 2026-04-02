/**
 * MigrationPage — top-level page that orchestrates the 3 migration states:
 *
 *  State 1 — WIZARD:   MigrationWizard (configure + confirm)
 *  State 2 — RUNNING:  MigrationProgressPanel (live SSE monitor)
 *  State 3 — DONE:     MigrationReport (final summary)
 */
import { useState } from "react";
import { Box, Typography } from "@mui/material";
import { SwapHoriz as MigrateIcon } from "@mui/icons-material";
import MigrationWizard from "@/components/migration/MigrationWizard";
import MigrationProgressPanel from "@/components/migration/MigrationProgressPanel";
import MigrationReport from "@/components/migration/MigrationReport";
import type { MigrationPlanRequest } from "@/types";

type Phase = "wizard" | "running" | "done";

export default function MigrationPage() {
  const [phase,   setPhase]   = useState<Phase>("wizard");
  const [jobId,   setJobId]   = useState<string | null>(null);
  const [request, setRequest] = useState<MigrationPlanRequest | null>(null);

  const handleStart = (req: MigrationPlanRequest, id: string) => {
    setRequest(req);
    setJobId(id);
    setPhase("running");
  };

  const handleDone = (_id: string) => {
    setPhase("done");
  };

  const handleReset = () => {
    setPhase("wizard");
    setJobId(null);
    setRequest(null);
  };

  return (
    <Box sx={{ display: "flex", flexDirection: "column", height: "100%", overflow: "hidden" }}>

      {/* Page header */}
      <Box
        sx={{
          display:      "flex",
          alignItems:   "center",
          gap:          1.5,
          px:           3,
          py:           1.5,
          borderBottom: "1px solid",
          borderColor:  "divider",
          flexShrink:   0,
        }}
      >
        <MigrateIcon sx={{ color: "primary.main" }} />
        <Box>
          <Typography variant="h6" fontWeight={700}>
            Migration Engine
          </Typography>
          <Typography variant="caption" color="text.secondary">
            {phase === "wizard"  && "Configure your cross-database migration"}
            {phase === "running" && `Job ${jobId} — streaming progress`}
            {phase === "done"    && `Job ${jobId} — completed`}
          </Typography>
        </Box>
      </Box>

      {/* Phase-driven content */}
      <Box sx={{ flex: 1, overflow: "hidden" }}>
        {phase === "wizard" && (
          <MigrationWizard
            onStart={handleStart}
            onCancel={() => {}}
          />
        )}

        {phase === "running" && jobId && request && (
          <MigrationProgressPanel
            jobId={jobId}
            request={request}
            onDone={handleDone}
          />
        )}

        {phase === "done" && jobId && (
          <MigrationReport
            jobId={jobId}
            onRetry={handleReset}
          />
        )}
      </Box>
    </Box>
  );
}
