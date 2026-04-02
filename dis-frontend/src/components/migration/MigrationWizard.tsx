/**
 * MigrationWizard — 5-step wizard for configuring a migration job.
 *
 * Steps:
 *  1. Source connection
 *  2. Target connection
 *  3. Table selection (checklist + search + select-all)
 *  4. Options (schema/data, batch size, error handling)
 *  5. Review & confirm
 *
 * Parent receives `onStart(request)` when the user confirms.
 * All step transitions are guarded — "Next" is disabled until the step is complete.
 */
import { useCallback, useEffect, useState } from "react";
import {
  Alert, Box, Button, Checkbox, Chip, CircularProgress,
  Divider, FormControl, FormControlLabel, FormHelperText,
  InputAdornment, InputLabel, MenuItem, Paper, Select,
  Slider, Step, StepLabel, Stepper, Switch, TextField,
  Tooltip, Typography,
} from "@mui/material";
import {
  ArrowBack, ArrowForward, Check, Search as SearchIcon,
  PlayArrow as StartIcon, Warning as WarnIcon,
} from "@mui/icons-material";
import { useQuery } from "@tanstack/react-query";
import { useConnectionStore } from "@/store/connectionStore";
import * as connectionApi from "@/api/connectionApi";
import * as migrationApi from "@/api/migrationApi";
import * as schemaApi from "@/api/schemaApi";
import type { MigrationPlanRequest } from "@/types";

interface Props {
  onStart:  (request: MigrationPlanRequest, jobId: string) => void;
  onCancel: () => void;
}

const STEPS = [
  "Source Connection",
  "Target Connection",
  "Select Tables",
  "Options",
  "Review & Confirm",
];

const DEFAULT_OPTIONS = {
  includeSchema:   true,
  includeData:     true,
  dropTargetFirst: false,
  batchSize:       500,
  continueOnError: false,
};

export default function MigrationWizard({ onStart, onCancel }: Props) {
  const [activeStep,   setActiveStep]   = useState(0);
  const [sourceConnId, setSourceConnId] = useState<string>("");
  const [targetConnId, setTargetConnId] = useState<string>("");
  const [tableSearch,  setTableSearch]  = useState("");
  const [selectedTbls, setSelectedTbls] = useState<Set<string>>(new Set());
  const [options,      setOptions]      = useState(DEFAULT_OPTIONS);
  const [submitting,   setSubmitting]   = useState(false);
  const [planError,    setPlanError]    = useState<string | null>(null);

  // Populate activeConnectionId as default source
  const activeConnId = useConnectionStore(s => s.activeConnectionId);
  useEffect(() => {
    if (activeConnId && !sourceConnId) setSourceConnId(activeConnId);
  }, [activeConnId, sourceConnId]);

  // All available connection profiles
  const { data: allConns = [] } = useQuery({
    queryKey: ["all-connections"],
    queryFn:  connectionApi.listAllProfiles,
    staleTime: 60_000,
  });

  // Source tables — load when source is chosen
  const { data: sourceObjects = [], isLoading: tablesLoading } = useQuery({
    queryKey: ["source-tables", sourceConnId],
    queryFn:  () => schemaApi.listObjects(sourceConnId),
    enabled:  !!sourceConnId && activeStep >= 2,
    staleTime: 60_000,
  });

  const tables = sourceObjects.filter(o => o.type === "TABLE");

  const filteredTables = tableSearch.trim()
    ? tables.filter(t => t.name.toLowerCase().includes(tableSearch.toLowerCase()))
    : tables;

  // ── Helpers ──────────────────────────────────────────────────────────────────

  const toggleTable = (name: string) => {
    setSelectedTbls(prev => {
      const next = new Set(prev);
      next.has(name) ? next.delete(name) : next.add(name);
      return next;
    });
  };

  const toggleAll = () => {
    if (selectedTbls.size === filteredTables.length) {
      setSelectedTbls(new Set());
    } else {
      setSelectedTbls(new Set(filteredTables.map(t => t.name)));
    }
  };

  const isStepValid = useCallback((step: number): boolean => {
    switch (step) {
      case 0: return !!sourceConnId;
      case 1: return !!targetConnId && targetConnId !== sourceConnId;
      case 2: return selectedTbls.size > 0;
      case 3: return options.batchSize >= 1 && options.batchSize <= 10_000;
      case 4: return true;
      default: return false;
    }
  }, [sourceConnId, targetConnId, selectedTbls, options]);

  const buildRequest = useCallback((): MigrationPlanRequest => {
    const sourceConn = allConns.find(c => c.id === sourceConnId);
    return {
      sourceConnectionId: sourceConnId,
      targetConnectionId: targetConnId,
      tables:             Array.from(selectedTbls),
      sourceSchema:       sourceConn?.schemaName ?? null,
      targetSchema:       null,
      ...options,
      tableNameMapping:   {},
    };
  }, [sourceConnId, targetConnId, selectedTbls, options, allConns]);

  const handleConfirm = async () => {
    setSubmitting(true);
    setPlanError(null);
    try {
      const request  = buildRequest();
      const response = await migrationApi.startMigration(request);
      onStart(request, response.jobId);
    } catch (e: unknown) {
      setPlanError((e as { message?: string })?.message ?? "Failed to start migration.");
    } finally {
      setSubmitting(false);
    }
  };

  // ── Source / Target connection selects (reused) ──────────────────────────────

  const ConnectionSelect = (
    { label, value, onChange, excluded }: {
      label: string; value: string;
      onChange: (v: string) => void; excluded?: string;
    }
  ) => (
    <FormControl fullWidth>
      <InputLabel>{label}</InputLabel>
      <Select
        label={label}
        value={value}
        onChange={e => onChange(e.target.value)}
      >
        {allConns.filter(c => c.id !== excluded).map(c => (
          <MenuItem key={c.id} value={c.id}>
            <Box sx={{ display: "flex", alignItems: "center", gap: 1 }}>
              <Chip label={c.type} size="small" sx={{ fontSize: 10, height: 18 }} />
              <Typography variant="body2">{c.name}</Typography>
              <Typography variant="caption" color="text.secondary" sx={{ ml: "auto" }}>
                {c.host}:{c.port}/{c.database}
              </Typography>
            </Box>
          </MenuItem>
        ))}
      </Select>
    </FormControl>
  );

  // ── Step content ──────────────────────────────────────────────────────────────

  const stepContent = [
    // Step 0 — Source connection
    <Box key={0} sx={{ display: "flex", flexDirection: "column", gap: 2 }}>
      <Typography color="text.secondary" variant="body2">
        Choose the database you want to migrate data <strong>from</strong>.
      </Typography>
      <ConnectionSelect
        label="Source Connection"
        value={sourceConnId}
        onChange={setSourceConnId}
      />
    </Box>,

    // Step 1 — Target connection
    <Box key={1} sx={{ display: "flex", flexDirection: "column", gap: 2 }}>
      <Typography color="text.secondary" variant="body2">
        Choose the database you want to migrate data <strong>to</strong>.
      </Typography>
      {targetConnId && targetConnId === sourceConnId && (
        <Alert severity="warning">Source and target cannot be the same connection.</Alert>
      )}
      <ConnectionSelect
        label="Target Connection"
        value={targetConnId}
        onChange={setTargetConnId}
        excluded={sourceConnId}
      />
    </Box>,

    // Step 2 — Table selection
    <Box key={2} sx={{ display: "flex", flexDirection: "column", gap: 1.5 }}>
      <Typography color="text.secondary" variant="body2">
        Select the tables to migrate. {selectedTbls.size > 0 && (
          <strong>{selectedTbls.size} selected</strong>
        )}
      </Typography>
      <TextField
        size="small"
        placeholder="Search tables…"
        value={tableSearch}
        onChange={e => setTableSearch(e.target.value)}
        InputProps={{ startAdornment: <InputAdornment position="start"><SearchIcon sx={{ fontSize: 18 }} /></InputAdornment> }}
      />
      {tablesLoading ? (
        <Box sx={{ display: "flex", justifyContent: "center", py: 3 }}>
          <CircularProgress size={28} />
        </Box>
      ) : (
        <Paper variant="outlined" sx={{ maxHeight: 320, overflowY: "auto", borderRadius: 1 }}>
          {/* Select all row */}
          <Box
            sx={{
              display: "flex", alignItems: "center", px: 1, py: 0.5,
              borderBottom: "1px solid", borderColor: "divider",
              bgcolor: "action.hover",
            }}
          >
            <Checkbox
              size="small"
              indeterminate={selectedTbls.size > 0 && selectedTbls.size < filteredTables.length}
              checked={filteredTables.length > 0 && selectedTbls.size === filteredTables.length}
              onChange={toggleAll}
            />
            <Typography variant="body2" fontWeight={600}>
              Select All ({filteredTables.length})
            </Typography>
          </Box>
          {filteredTables.map(t => (
            <Box
              key={t.name}
              sx={{
                display: "flex", alignItems: "center", px: 1, py: 0.25,
                "&:hover": { bgcolor: "action.hover" },
                cursor: "pointer",
              }}
              onClick={() => toggleTable(t.name)}
            >
              <Checkbox size="small" checked={selectedTbls.has(t.name)} />
              <Typography variant="body2" sx={{ fontFamily: "monospace" }}>
                {t.schema ? `${t.schema}.` : ""}{t.name}
              </Typography>
            </Box>
          ))}
          {filteredTables.length === 0 && (
            <Box sx={{ p: 2, textAlign: "center", opacity: 0.5 }}>
              <Typography variant="body2">No tables found.</Typography>
            </Box>
          )}
        </Paper>
      )}
    </Box>,

    // Step 3 — Options
    <Box key={3} sx={{ display: "flex", flexDirection: "column", gap: 2.5 }}>
      <Box sx={{ display: "flex", flexDirection: "column", gap: 1.5 }}>
        <FormControlLabel
          control={<Switch checked={options.includeSchema} onChange={e => setOptions(o => ({ ...o, includeSchema: e.target.checked }))} />}
          label={<Box><Typography variant="body2" fontWeight={500}>Include Schema (DDL)</Typography><Typography variant="caption" color="text.secondary">Create tables in the target if they don't exist.</Typography></Box>}
        />
        <FormControlLabel
          control={<Switch checked={options.includeData} onChange={e => setOptions(o => ({ ...o, includeData: e.target.checked }))} />}
          label={<Box><Typography variant="body2" fontWeight={500}>Include Data (DML)</Typography><Typography variant="caption" color="text.secondary">Copy rows from source to target.</Typography></Box>}
        />
        <FormControlLabel
          control={<Switch checked={options.dropTargetFirst} onChange={e => setOptions(o => ({ ...o, dropTargetFirst: e.target.checked }))} color="error" />}
          label={
            <Box sx={{ display: "flex", alignItems: "center", gap: 0.5 }}>
              <Box>
                <Typography variant="body2" fontWeight={500}>Drop Target Tables First</Typography>
                <Typography variant="caption" color="text.secondary">WARNING: destroys existing data in target.</Typography>
              </Box>
              <WarnIcon sx={{ fontSize: 16, color: "warning.main" }} />
            </Box>
          }
        />
        <FormControlLabel
          control={<Switch checked={options.continueOnError} onChange={e => setOptions(o => ({ ...o, continueOnError: e.target.checked }))} />}
          label={<Box><Typography variant="body2" fontWeight={500}>Continue on Error</Typography><Typography variant="caption" color="text.secondary">Skip failed tables instead of aborting the whole job.</Typography></Box>}
        />
      </Box>
      <Divider />
      <Box>
        <Typography variant="body2" fontWeight={500} gutterBottom>
          Batch Size: <strong>{options.batchSize.toLocaleString()} rows</strong>
        </Typography>
        <Slider
          value={options.batchSize}
          min={100} max={10_000} step={100}
          onChange={(_, v) => setOptions(o => ({ ...o, batchSize: v as number }))}
          marks={[{ value: 100, label: "100" }, { value: 5000, label: "5k" }, { value: 10_000, label: "10k" }]}
          valueLabelDisplay="auto"
          sx={{ mt: 2 }}
        />
        <FormHelperText>Larger batches are faster but use more memory.</FormHelperText>
      </Box>
    </Box>,

    // Step 4 — Review
    <Box key={4} sx={{ display: "flex", flexDirection: "column", gap: 2 }}>
      <Typography color="text.secondary" variant="body2">
        Review your migration plan before starting.
      </Typography>
      {planError && <Alert severity="error">{planError}</Alert>}
      {[
        ["Source", allConns.find(c => c.id === sourceConnId)?.name ?? sourceConnId],
        ["Target", allConns.find(c => c.id === targetConnId)?.name ?? targetConnId],
        ["Tables", `${selectedTbls.size} table${selectedTbls.size !== 1 ? "s" : ""}`],
        ["Include Schema", options.includeSchema ? "Yes" : "No"],
        ["Include Data", options.includeData ? "Yes" : "No"],
        ["Drop Target First", options.dropTargetFirst ? "⚠ Yes" : "No"],
        ["Batch Size", options.batchSize.toLocaleString()],
        ["Continue on Error", options.continueOnError ? "Yes" : "No"],
      ].map(([k, v]) => (
        <Box key={k} sx={{ display: "flex", justifyContent: "space-between", py: 0.75, borderBottom: "1px solid", borderColor: "divider" }}>
          <Typography variant="body2" color="text.secondary">{k}</Typography>
          <Typography variant="body2" fontWeight={500}>{v}</Typography>
        </Box>
      ))}
      <Box sx={{ mt: 1 }}>
        <Typography variant="caption" color="text.secondary">
          Tables selected:
        </Typography>
        <Box sx={{ display: "flex", flexWrap: "wrap", gap: 0.5, mt: 0.5 }}>
          {Array.from(selectedTbls).map(t => (
            <Chip key={t} label={t} size="small" sx={{ fontFamily: "monospace", fontSize: 11 }} />
          ))}
        </Box>
      </Box>
    </Box>,
  ];

  // ── Render ────────────────────────────────────────────────────────────────────

  return (
    <Box sx={{ display: "flex", flexDirection: "column", height: "100%" }}>
      {/* Stepper */}
      <Box sx={{ px: 3, pt: 2, pb: 1 }}>
        <Stepper activeStep={activeStep} alternativeLabel>
          {STEPS.map((label, idx) => (
            <Step key={label} completed={activeStep > idx}>
              <StepLabel>{label}</StepLabel>
            </Step>
          ))}
        </Stepper>
      </Box>

      <Divider />

      {/* Step content */}
      <Box sx={{ flex: 1, overflowY: "auto", p: 3 }}>
        {stepContent[activeStep]}
      </Box>

      <Divider />

      {/* Navigation buttons */}
      <Box sx={{ display: "flex", justifyContent: "space-between", px: 3, py: 2 }}>
        <Button
          variant="outlined"
          startIcon={activeStep === 0 ? undefined : <ArrowBack />}
          onClick={activeStep === 0 ? onCancel : () => setActiveStep(s => s - 1)}
        >
          {activeStep === 0 ? "Cancel" : "Back"}
        </Button>

        {activeStep < STEPS.length - 1 ? (
          <Tooltip title={!isStepValid(activeStep) ? "Complete this step before continuing" : ""}>
            <span>
              <Button
                variant="contained"
                endIcon={<ArrowForward />}
                disabled={!isStepValid(activeStep)}
                onClick={() => setActiveStep(s => s + 1)}
              >
                Next
              </Button>
            </span>
          </Tooltip>
        ) : (
          <Button
            variant="contained"
            color="success"
            startIcon={submitting ? <CircularProgress size={16} color="inherit" /> : <StartIcon />}
            disabled={submitting}
            onClick={handleConfirm}
          >
            {submitting ? "Starting…" : "Start Migration"}
          </Button>
        )}
      </Box>
    </Box>
  );
}
