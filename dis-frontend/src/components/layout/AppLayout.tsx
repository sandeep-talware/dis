/**
 * Root layout — TopBar + Sidebar + scrollable main content area.
 * All pages are rendered in the content slot.
 */
import { Box } from "@mui/material";
import TopBar from "./TopBar";
import Sidebar from "./Sidebar";

interface AppLayoutProps {
  children: React.ReactNode;
}

export default function AppLayout({ children }: AppLayoutProps) {
  return (
    <Box sx={{ display: "flex", height: "100vh", overflow: "hidden" }}>
      <TopBar />
      <Sidebar />
      <Box
        component="main"
        sx={{
          flex: 1,
          display: "flex",
          flexDirection: "column",
          overflow: "hidden",
          pt: "56px",   // below TopBar
          bgcolor: "background.default",
          minWidth: 0,  // prevent flex child overflow
        }}
      >
        {children}
      </Box>
    </Box>
  );
}
