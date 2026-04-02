/**
 * SettingsPage — application settings and diagnostics.
 *
 * Sections:
 * 1. Connection Management — hot-reload YAML profiles
 * 2. Appearance — theme toggle (dark/light)
 * 3. Session — session ID, history count, clear conversation
 * 4. API Health — live health check against Spring Boot Actuator
 */
import { useState } from "react";
import {
  Alert, Box, Button, Card, CardContent, CardHeader,
  Chip, CircularProgress, Divider, FormControlLabel,
  Switch, Tooltip, Typography,
} from "@mui/material";
import {
  Settings as SettingsIcon,
  Refresh as RefreshIcon,
  DeleteSweep as ClearIcon,
  WbSunny as LightIcon,
  DarkMode as DarkIcon,
  CheckCircle as HealthyIcon,
  Error as UnhealthyIcon,
  ContentCopy as CopyIcon,
  Check as CheckIcon,
} from "@mui/icons-material";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { refreshProfiles } from "@/api/connectionApi";
import { clearHistory } from "@/api/queryApi";
import { useUiStore } from "@/store/uiStore";
import { useSessionStore } from "@/store/sessionStore";
import apiClient from "@/api/client";

interface HealthResponse {
  status: string;
  components?: Record<string, { status: string }>;
}

function SettingsSection({
  title, children,
}: { title: string; children: React.ReactNode }) {
  return (
    <Card elevation={0} sx={{ border: "1px solid", borderColor: "divider", borderRadius: 2, mb: 2.5 }}>
      <CardHeader
        title={<Typography variant="subtitle1" fontWeight={700}>{title}</Typography>}
        sx={{ pb: 0 }}
      />
      <Divider sx={{ mt: 1 }} />
      <CardContent>{children}</CardContent>
    </Card>
  );
}

export default function SettingsPage() {
  const qc             = useQueryClient();
  const themeMode      = useUiStore(s => s.themeMode);
  const toggleTheme    = useUiStore(s => s.toggleTheme);
  const sessionId      = useSessionStore(s => s.sessionId);
  const messages       = useSessionStore(s => s.messages);
  const clearMessages  = useSessionStore(s => s.clearMessages);
  const resetSession   = useSessionStore(s => s.resetSession);
  const [copiedSid, setCopiedSid] = useState(false);

  // ── Reload connections ──────────────────────────────────────────────────────
  const reloadMutation = useMutation({
    mutationFn: refreshProfiles,
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ["all-connections"] });
      qc.invalidateQueries({ queryKey: ["connection-health"] });
    },
  });

  // ── Clear history ───────────────────────────────────────────────────────────
  const clearMutation = useMutation({
    mutationFn: () => clearHistory(sessionId),
    onSuccess:  () => clearMessages(),
  });

  // ── API health ──────────────────────────────────────────────────────────────
  const {
    data:      health,
    isLoading: healthLoading,
    isError:   healthError,
    refetch:   refetchHealth,
  } = useQuery<HealthResponse>({
    queryKey:  ["api-health"],
    queryFn:   () => apiClient.get<HealthResponse>("/actuator/health").then(r => r.data),
    staleTime: 30_000,
    retry:     1,
  });

  const isHealthy = !healthError && health?.status === "UP";

  const copySessionId = () => {
    navigator.clipboard.writeText(sessionId);
    setCopiedSid(true);
    setTimeout(() => setCopiedSid(false), 2000);
  };

  return (
    <Box sx={{ display: "flex", flexDirection: "column", height: "100%", overflow: "hidden" }}>

      {/* Header */}
      <Box sx={{ display: "flex", alignItems: "center", gap: 1.5, px: 3, py: 1.5, borderBottom: "1px solid", borderColor: "divider", flexShrink: 0 }}>
        <SettingsIcon sx={{ color: "primary.main" }} />
        <Typography variant="h6" fontWeight={700}>Settings</Typography>
      </Box>

      <Box sx={{ flex: 1, overflowY: "auto", p: 3, maxWidth: 720, mx: "auto", width: "100%" }}>

        {/* ── 1. Connection Management ── */}
        <SettingsSection title="Connection Management">
          <Typography variant="body2" color="text.secondary" sx={{ mb: 2 }}>
            Hot-reload your YAML connection profiles without restarting the server.
          </Typography>
          {reloadMutation.isSuccess && (
            <Alert severity="success" sx={{ mb: 2 }}>
              Profiles reloaded: {reloadMutation.data?.totalProfiles} connections across{" "}
              {reloadMutation.data?.files?.length} file{reloadMutation.data?.files?.length !== 1 ? "s" : ""}.
            </Alert>
          )}
          {reloadMutation.isError && (
            <Alert severity="error" sx={{ mb: 2 }}>Failed to reload profiles. Check server logs.</Alert>
          )}
          <Button
            variant="outlined"
            startIcon={reloadMutation.isPending ? <CircularProgress size={16} color="inherit" /> : <RefreshIcon />}
            disabled={reloadMutation.isPending}
            onClick={() => reloadMutation.mutate()}
          >
            {reloadMutation.isPending ? "Reloading…" : "Hot Reload Connections"}
          </Button>
        </SettingsSection>

        {/* ── 2. Appearance ── */}
        <SettingsSection title="Appearance">
          <Box sx={{ display: "flex", alignItems: "center", justifyContent: "space-between" }}>
            <Box sx={{ display: "flex", alignItems: "center", gap: 1 }}>
              {themeMode === "dark" ? <DarkIcon sx={{ color: "text.secondary" }} /> : <LightIcon sx={{ color: "warning.main" }} />}
              <Box>
                <Typography variant="body2" fontWeight={500}>
                  {themeMode === "dark" ? "Dark Mode" : "Light Mode"}
                </Typography>
                <Typography variant="caption" color="text.secondary">
                  Preference is persisted in localStorage.
                </Typography>
              </Box>
            </Box>
            <FormControlLabel
              control={
                <Switch
                  checked={themeMode === "dark"}
                  onChange={toggleTheme}
                  color="primary"
                />
              }
              label=""
              sx={{ m: 0 }}
            />
          </Box>
        </SettingsSection>

        {/* ── 3. Session ── */}
        <SettingsSection title="Session">
          <Box sx={{ display: "flex", flexDirection: "column", gap: 2 }}>
            {/* Session ID */}
            <Box>
              <Typography variant="body2" color="text.secondary" gutterBottom>
                Session ID
              </Typography>
              <Box
                sx={{
                  display:      "flex",
                  alignItems:   "center",
                  gap:          1,
                  bgcolor:      "action.hover",
                  p:            1.5,
                  borderRadius: 1,
                }}
              >
                <Typography
                  variant="body2"
                  sx={{ fontFamily: "monospace", flex: 1, wordBreak: "break-all", fontSize: 12 }}
                >
                  {sessionId}
                </Typography>
                <Tooltip title={copiedSid ? "Copied!" : "Copy"}>
                  <Box
                    component="span"
                    sx={{ cursor: "pointer", color: "text.secondary", "&:hover": { color: "primary.main" } }}
                    onClick={copySessionId}
                  >
                    {copiedSid ? <CheckIcon sx={{ fontSize: 16 }} /> : <CopyIcon sx={{ fontSize: 16 }} />}
                  </Box>
                </Tooltip>
              </Box>
            </Box>

            {/* History count */}
            <Box sx={{ display: "flex", alignItems: "center", justifyContent: "space-between" }}>
              <Box>
                <Typography variant="body2" fontWeight={500}>Conversation History</Typography>
                <Typography variant="caption" color="text.secondary">
                  {messages.length} message{messages.length !== 1 ? "s" : ""} in current session.
                </Typography>
              </Box>
              <Box sx={{ display: "flex", gap: 1 }}>
                <Button
                  size="small"
                  variant="outlined"
                  color="warning"
                  startIcon={clearMutation.isPending ? <CircularProgress size={14} color="inherit" /> : <ClearIcon />}
                  disabled={clearMutation.isPending || messages.length === 0}
                  onClick={() => clearMutation.mutate()}
                >
                  Clear History
                </Button>
                <Button
                  size="small"
                  variant="outlined"
                  color="error"
                  onClick={resetSession}
                >
                  New Session
                </Button>
              </Box>
            </Box>

            {clearMutation.isSuccess && (
              <Alert severity="success">Conversation history cleared.</Alert>
            )}
          </Box>
        </SettingsSection>

        {/* ── 4. API Health ── */}
        <SettingsSection title="API Health">
          <Box sx={{ display: "flex", alignItems: "center", justifyContent: "space-between", mb: 2 }}>
            <Box sx={{ display: "flex", alignItems: "center", gap: 1.5 }}>
              {healthLoading ? (
                <CircularProgress size={20} />
              ) : isHealthy ? (
                <HealthyIcon sx={{ color: "success.main", fontSize: 24 }} />
              ) : (
                <UnhealthyIcon sx={{ color: "error.main", fontSize: 24 }} />
              )}
              <Box>
                <Typography variant="body2" fontWeight={600}>
                  {healthLoading ? "Checking…" : isHealthy ? "Backend Online" : "Backend Unreachable"}
                </Typography>
                <Typography variant="caption" color="text.secondary">
                  Spring Boot actuator — localhost:8080
                </Typography>
              </Box>
            </Box>
            <Button
              size="small"
              variant="outlined"
              startIcon={<RefreshIcon />}
              onClick={() => refetchHealth()}
            >
              Recheck
            </Button>
          </Box>

          {/* Component breakdown */}
          {health?.components && (
            <Box sx={{ display: "flex", flexWrap: "wrap", gap: 1 }}>
              {Object.entries(health.components).map(([name, comp]) => (
                <Chip
                  key={name}
                  label={`${name}: ${comp.status}`}
                  color={comp.status === "UP" ? "success" : "error"}
                  variant="outlined"
                  size="small"
                  sx={{ fontFamily: "monospace", fontSize: 11 }}
                />
              ))}
            </Box>
          )}

          {healthError && (
            <Alert severity="error" sx={{ mt: 1 }}>
              Cannot reach backend. Make sure the Spring Boot server is running on port 8080.
            </Alert>
          )}
        </SettingsSection>

      </Box>
    </Box>
  );
}
