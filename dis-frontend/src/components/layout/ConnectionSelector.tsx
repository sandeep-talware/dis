/**
 * ConnectionSelector — two-step dropdown: select YAML file → select profile → activate.
 * Shows active connection as a coloured badge in the TopBar.
 */
import { useState } from "react";
import {
  Box, Button, Chip, CircularProgress, Divider, FormControl,
  InputLabel, MenuItem, Select, SelectChangeEvent, Tooltip, Typography,
} from "@mui/material";
import { Storage as DbIcon, CheckCircle as OkIcon } from "@mui/icons-material";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import * as connApi from "@/api/connectionApi";
import { useConnectionStore } from "@/store/connectionStore";
import { useSessionStore } from "@/store/sessionStore";
import type { ConnectionProfileSummary } from "@/types";

const DB_COLOURS: Record<string, string> = {
  ORACLE:     "#F80000",
  POSTGRESQL: "#336791",
  MSSQL:      "#CC2927",
};

export default function ConnectionSelector() {
  const qc = useQueryClient();
  const sessionId = useSessionStore(s => s.sessionId);
  const { activeConnectionId, activeFile, setActiveConnectionId, setActiveFile } = useConnectionStore();
  const [selectedFile, setSelectedFile] = useState<string>(activeFile ?? "");
  const [selectedProfileId, setSelectedProfileId] = useState<string>(activeConnectionId ?? "");

  // Load file list
  const { data: files = [], isLoading: filesLoading } = useQuery({
    queryKey: ["connection-files"],
    queryFn:  connApi.listFiles,
    staleTime: 60_000,
  });

  // Load profiles for selected file
  const { data: profiles = [], isLoading: profilesLoading } = useQuery({
    queryKey: ["connection-profiles", selectedFile],
    queryFn:  () => connApi.listProfilesInFile(selectedFile),
    enabled:  !!selectedFile,
  });

  // Get active profile
  const { data: activeProfile } = useQuery({
    queryKey: ["active-connection", sessionId],
    queryFn:  () => connApi.getActiveProfile(sessionId),
    enabled:  !!activeConnectionId,
    retry:    false,
  });

  const activate = useMutation({
    mutationFn: ({ profileId }: { profileId: string }) =>
      connApi.activateProfile(sessionId, profileId),
    onSuccess: (data) => {
      setActiveConnectionId(data.profile.id);
      setActiveFile(selectedFile);
      qc.invalidateQueries({ queryKey: ["active-connection"] });
    },
  });

  const handleActivate = () => {
    if (selectedProfileId) activate.mutate({ profileId: selectedProfileId });
  };

  return (
    <Box sx={{ display: "flex", alignItems: "center", gap: 1, minWidth: 520 }}>
      {/* File selector */}
      <FormControl size="small" sx={{ minWidth: 160 }}>
        <InputLabel>Config file</InputLabel>
        <Select
          value={selectedFile}
          label="Config file"
          onChange={(e: SelectChangeEvent) => {
            setSelectedFile(e.target.value);
            setSelectedProfileId("");
          }}
          disabled={filesLoading}
        >
          {files.map(f => (
            <MenuItem key={f} value={f}>{f}</MenuItem>
          ))}
        </Select>
      </FormControl>

      {/* Profile selector */}
      <FormControl size="small" sx={{ minWidth: 200 }} disabled={!selectedFile || profilesLoading}>
        <InputLabel>Connection</InputLabel>
        <Select
          value={selectedProfileId}
          label="Connection"
          onChange={(e: SelectChangeEvent) => setSelectedProfileId(e.target.value)}
        >
          {profiles.map((p: ConnectionProfileSummary) => (
            <MenuItem key={p.id} value={p.id}>
              <Box sx={{ display: "flex", alignItems: "center", gap: 1 }}>
                <Box
                  sx={{
                    width: 8, height: 8, borderRadius: "50%",
                    bgcolor: DB_COLOURS[p.type] ?? "#666",
                  }}
                />
                <span>{p.name}</span>
                <Typography variant="caption" color="text.secondary" sx={{ ml: 0.5 }}>
                  {p.type}
                </Typography>
              </Box>
            </MenuItem>
          ))}
        </Select>
      </FormControl>

      {/* Activate button */}
      <Button
        variant="contained"
        size="small"
        disabled={!selectedProfileId || activate.isPending}
        onClick={handleActivate}
        sx={{ whiteSpace: "nowrap" }}
      >
        {activate.isPending ? <CircularProgress size={16} /> : "Connect"}
      </Button>

      {/* Active connection badge */}
      {activeProfile && (
        <Tooltip title={`${activeProfile.host}:${activeProfile.port}/${activeProfile.database}`}>
          <Chip
            icon={<OkIcon sx={{ fontSize: 14 }} />}
            label={activeProfile.name}
            size="small"
            sx={{
              bgcolor: DB_COLOURS[activeProfile.type] ?? "#666",
              color: "white",
              "& .MuiChip-icon": { color: "white" },
              fontWeight: 600,
              maxWidth: 180,
            }}
          />
        </Tooltip>
      )}
    </Box>
  );
}
