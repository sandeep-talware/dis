import { AppBar, Box, IconButton, Toolbar, Tooltip, Typography } from "@mui/material";
import {
  Menu as MenuIcon,
  DarkMode as DarkIcon,
  LightMode as LightIcon,
  Storage as LogoIcon,
} from "@mui/icons-material";
import { useUiStore } from "@/store/uiStore";
import ConnectionSelector from "./ConnectionSelector";

export default function TopBar() {
  const { themeMode, toggleTheme, toggleSidebar } = useUiStore();

  return (
    <AppBar
      position="fixed"
      elevation={0}
      sx={{
        zIndex: t => t.zIndex.drawer + 1,
        borderBottom: "1px solid",
        borderColor: "divider",
        bgcolor: "background.paper",
        color: "text.primary",
      }}
    >
      <Toolbar sx={{ gap: 1.5, minHeight: "56px !important" }}>
        {/* Sidebar toggle */}
        <IconButton edge="start" onClick={toggleSidebar} size="small">
          <MenuIcon />
        </IconButton>

        {/* Logo */}
        <Box sx={{ display: "flex", alignItems: "center", gap: 0.75 }}>
          <LogoIcon sx={{ color: "primary.main", fontSize: 22 }} />
          <Typography
            variant="subtitle1"
            fontWeight={700}
            sx={{ letterSpacing: "-0.3px", whiteSpace: "nowrap" }}
          >
            DIS
          </Typography>
          <Typography variant="caption" color="text.secondary" sx={{ display: { xs: "none", sm: "block" } }}>
            Database Intelligence
          </Typography>
        </Box>

        {/* Divider */}
        <Box sx={{ borderLeft: "1px solid", borderColor: "divider", height: 24, mx: 0.5 }} />

        {/* Connection selector — takes remaining space */}
        <Box sx={{ flex: 1, overflow: "hidden" }}>
          <ConnectionSelector />
        </Box>

        {/* Theme toggle */}
        <Tooltip title={`Switch to ${themeMode === "dark" ? "light" : "dark"} mode`}>
          <IconButton onClick={toggleTheme} size="small">
            {themeMode === "dark" ? <LightIcon /> : <DarkIcon />}
          </IconButton>
        </Tooltip>
      </Toolbar>
    </AppBar>
  );
}
