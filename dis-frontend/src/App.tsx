/**
 * Root application component.
 *
 * Responsibilities:
 * - MUI theme provisioning (light/dark from Zustand store)
 * - React Query client provisioning
 * - React Router routing (all routes in AppLayout)
 */
import { useMemo } from "react";
import { BrowserRouter, Navigate, Route, Routes } from "react-router-dom";
import { CssBaseline, ThemeProvider, createTheme } from "@mui/material";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { ReactQueryDevtools } from "@tanstack/react-query-devtools";
import { useUiStore } from "@/store/uiStore";
import AppLayout from "@/components/layout/AppLayout";
import ChatPage from "@/pages/ChatPage";
import SchemaPage from "@/pages/SchemaPage";
import DashboardPage from "@/pages/DashboardPage";
import MigrationPage from "@/pages/MigrationPage";
import SavedQueriesPage from "@/pages/SavedQueriesPage";
import ToolsPage from "@/pages/ToolsPage";
import SettingsPage from "@/pages/SettingsPage";

const queryClient = new QueryClient({
  defaultOptions: {
    queries: {
      staleTime:      30_000,   // 30s before refetch
      gcTime:         300_000,  // 5min before garbage collection
      retry:          2,
      refetchOnWindowFocus: false,
    },
  },
});

function buildTheme(mode: "light" | "dark") {
  return createTheme({
    palette: {
      mode,
      primary:    { main: "#1565C0" },
      secondary:  { main: "#00BCD4" },
      background: {
        default: mode === "dark" ? "#0d0d14" : "#f5f5f5",
        paper:   mode === "dark" ? "#141420" : "#ffffff",
      },
    },
    typography: {
      fontFamily: '"Inter", "Roboto", "Helvetica", "Arial", sans-serif',
      h5:   { fontWeight: 600 },
      h6:   { fontWeight: 600 },
      body2:{ lineHeight: 1.6 },
    },
    shape: { borderRadius: 8 },
    components: {
      MuiButton: {
        styleOverrides: { root: { textTransform: "none", fontWeight: 600 } },
      },
      MuiChip: {
        styleOverrides: { root: { fontWeight: 500 } },
      },
      MuiAppBar: {
        defaultProps: { elevation: 0 },
      },
    },
  });
}

export default function App() {
  const themeMode = useUiStore(s => s.themeMode);
  const theme = useMemo(() => buildTheme(themeMode), [themeMode]);

  return (
    <QueryClientProvider client={queryClient}>
      <ThemeProvider theme={theme}>
        <CssBaseline />
        <BrowserRouter>
          <AppLayout>
            <Routes>
              <Route path="/"          element={<Navigate to="/dashboard" replace />} />
              <Route path="/dashboard" element={<DashboardPage />} />
              <Route path="/chat"      element={<ChatPage />} />
              <Route path="/schema"    element={<SchemaPage />} />
              <Route path="/migration" element={<MigrationPage />} />
              <Route path="/saved"     element={<SavedQueriesPage />} />
              <Route path="/tools"     element={<ToolsPage />} />
              <Route path="/settings"  element={<SettingsPage />} />
              <Route path="*"          element={<Navigate to="/dashboard" replace />} />
            </Routes>
          </AppLayout>
        </BrowserRouter>
      </ThemeProvider>
      <ReactQueryDevtools initialIsOpen={false} />
    </QueryClientProvider>
  );
}
