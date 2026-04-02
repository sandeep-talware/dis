/**
 * DashboardPage — home page of DIS.
 *
 * Layout:
 *  - Hero greeting + subtitle
 *  - 4 quick-stat cards (Active Connections, Queries Today, Saved Queries, Migrations Run)
 *  - Quick-action buttons
 *  - Two-column row: Recent Queries table | Connection Health grid
 */
import { useQuery } from "@tanstack/react-query";
import { useNavigate } from "react-router-dom";
import {
  Alert, Box, Button, Card, CardContent, CardHeader,
  Chip, CircularProgress, Divider, Grid, Tooltip, Typography,
} from "@mui/material";
import {
  Chat as ChatIcon,
  AccountTree as SchemaIcon,
  SwapHoriz as MigrateIcon,
  Cable as ConnectionIcon,
  QueryStats as QueryIcon,
  Bookmark as SavedIcon,
  Timeline as MigIcon,
  CheckCircle as HealthyIcon,
  Error as UnhealthyIcon,
  HelpOutline as UnknownIcon,
  Add as AddIcon,
} from "@mui/icons-material";
import { useConnectionStore } from "@/store/connectionStore";
import StatCard from "@/components/dashboard/StatCard";
import RecentQueriesWidget from "@/components/dashboard/RecentQueriesWidget";
import * as dashApi from "@/api/dashboardApi";

export default function DashboardPage() {
  const navigate          = useNavigate();
  const activeConnId      = useConnectionStore(s => s.activeConnectionId);
  const allConnections    = useConnectionStore(s => s.availableConnections);

  const { data: stats, isLoading: statsLoading } = useQuery({
    queryKey:  ["dashboard-stats"],
    queryFn:   dashApi.getStats,
    staleTime: 60_000,
    retry:     1,
  });

  const { data: recentQueries = [], isLoading: historyLoading } = useQuery({
    queryKey:  ["dashboard-history"],
    queryFn:   () => dashApi.getRecentQueries(10),
    staleTime: 30_000,
    retry:     1,
  });

  const { data: connectionHealth = [] } = useQuery({
    queryKey:  ["connection-health"],
    queryFn:   dashApi.getConnectionHealth,
    staleTime: 30_000,
    retry:     1,
  });

  return (
    <Box sx={{ p: 3, overflowY: "auto", height: "100%" }}>

      {/* ── Header ── */}
      <Box sx={{ mb: 3 }}>
        <Typography variant="h4" fontWeight={700}>
          Dashboard
        </Typography>
        <Typography variant="body2" color="text.secondary" sx={{ mt: 0.5 }}>
          Welcome back. Here's what's happening across your databases.
        </Typography>
      </Box>

      {/* ── No connection banner ── */}
      {!activeConnId && (
        <Alert
          severity="info"
          sx={{ mb: 3 }}
          action={
            <Button size="small" color="inherit" onClick={() => navigate("/chat")}>
              Connect
            </Button>
          }
        >
          No active connection. Select a database connection to unlock query features.
        </Alert>
      )}

      {/* ── Stat Cards ── */}
      <Grid container spacing={2.5} sx={{ mb: 3 }}>
        <Grid item xs={12} sm={6} md={3}>
          <StatCard
            label="Active Connections"
            value={stats?.activeConnections ?? allConnections.length}
            icon={ConnectionIcon}
            iconColor="#1565C0"
            gradient="linear-gradient(180deg, #1565C0 0%, #42A5F5 100%)"
            loading={statsLoading}
          />
        </Grid>
        <Grid item xs={12} sm={6} md={3}>
          <StatCard
            label="Queries Today"
            value={stats?.queriesToday ?? null}
            icon={QueryIcon}
            iconColor="#7C3AED"
            gradient="linear-gradient(180deg, #7C3AED 0%, #C084FC 100%)"
            loading={statsLoading}
          />
        </Grid>
        <Grid item xs={12} sm={6} md={3}>
          <StatCard
            label="Saved Queries"
            value={stats?.savedQueries ?? null}
            icon={SavedIcon}
            iconColor="#00897B"
            gradient="linear-gradient(180deg, #00897B 0%, #4DD0E1 100%)"
            loading={statsLoading}
          />
        </Grid>
        <Grid item xs={12} sm={6} md={3}>
          <StatCard
            label="Migrations Run"
            value={stats?.migrationsRun ?? null}
            icon={MigIcon}
            iconColor="#E65100"
            gradient="linear-gradient(180deg, #E65100 0%, #FFA726 100%)"
            loading={statsLoading}
          />
        </Grid>
      </Grid>

      {/* ── Quick Actions ── */}
      <Box sx={{ display: "flex", gap: 1.5, mb: 3, flexWrap: "wrap" }}>
        <Button
          variant="contained"
          startIcon={<ChatIcon />}
          onClick={() => navigate("/chat")}
          sx={{ borderRadius: 2, fontWeight: 600 }}
        >
          New Query
        </Button>
        <Button
          variant="outlined"
          startIcon={<SchemaIcon />}
          onClick={() => navigate("/schema")}
          sx={{ borderRadius: 2 }}
        >
          Explore Schema
        </Button>
        <Button
          variant="outlined"
          startIcon={<MigrateIcon />}
          onClick={() => navigate("/migration")}
          sx={{ borderRadius: 2 }}
        >
          New Migration
        </Button>
        <Button
          variant="outlined"
          startIcon={<AddIcon />}
          onClick={() => navigate("/saved")}
          sx={{ borderRadius: 2 }}
        >
          Saved Queries
        </Button>
      </Box>

      {/* ── Two-column content row ── */}
      <Grid container spacing={2.5}>

        {/* Recent Queries */}
        <Grid item xs={12} lg={8}>
          <Card elevation={0} sx={{ border: "1px solid", borderColor: "divider", borderRadius: 2, height: "100%" }}>
            <CardHeader
              title={
                <Typography variant="subtitle1" fontWeight={600}>
                  Recent Queries
                </Typography>
              }
              action={
                <Button size="small" onClick={() => navigate("/chat")}>
                  View All
                </Button>
              }
              sx={{ pb: 0 }}
            />
            <Divider sx={{ mt: 1 }} />
            <CardContent sx={{ pt: 1, px: 1 }}>
              <RecentQueriesWidget queries={recentQueries} loading={historyLoading} />
            </CardContent>
          </Card>
        </Grid>

        {/* Connection Health */}
        <Grid item xs={12} lg={4}>
          <Card elevation={0} sx={{ border: "1px solid", borderColor: "divider", borderRadius: 2, height: "100%" }}>
            <CardHeader
              title={
                <Typography variant="subtitle1" fontWeight={600}>
                  Connection Health
                </Typography>
              }
              sx={{ pb: 0 }}
            />
            <Divider sx={{ mt: 1 }} />
            <CardContent sx={{ pt: 1.5 }}>
              {connectionHealth.length === 0 ? (
                <Box sx={{ textAlign: "center", opacity: 0.5, py: 3 }}>
                  <Typography variant="body2" color="text.secondary">
                    No connections registered.
                  </Typography>
                </Box>
              ) : (
                <Box sx={{ display: "flex", flexDirection: "column", gap: 1 }}>
                  {connectionHealth.map(conn => (
                    <Box
                      key={conn.profileId}
                      sx={{
                        display:      "flex",
                        alignItems:   "center",
                        gap:          1.5,
                        p:            1,
                        borderRadius: 1,
                        bgcolor:      "action.hover",
                      }}
                    >
                      {conn.healthy === null ? (
                        <Tooltip title="Not yet tested"><UnknownIcon sx={{ fontSize: 18, color: "text.disabled" }} /></Tooltip>
                      ) : conn.healthy ? (
                        <Tooltip title={`${conn.latencyMs}ms`}><HealthyIcon sx={{ fontSize: 18, color: "success.main" }} /></Tooltip>
                      ) : (
                        <Tooltip title="Unreachable"><UnhealthyIcon sx={{ fontSize: 18, color: "error.main" }} /></Tooltip>
                      )}
                      <Box sx={{ flex: 1, minWidth: 0 }}>
                        <Typography variant="body2" fontWeight={500} noWrap>
                          {conn.name}
                        </Typography>
                        <Typography variant="caption" color="text.secondary" noWrap>
                          {conn.host}
                        </Typography>
                      </Box>
                      <Chip
                        label={conn.type}
                        size="small"
                        sx={{ fontSize: 10, height: 18, fontFamily: "monospace" }}
                      />
                    </Box>
                  ))}
                </Box>
              )}
            </CardContent>
          </Card>
        </Grid>

      </Grid>
    </Box>
  );
}
