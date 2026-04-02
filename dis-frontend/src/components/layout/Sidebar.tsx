import {
  Box, Collapse, Drawer, List, ListItem, ListItemButton,
  ListItemIcon, ListItemText, Tooltip, Typography,
} from "@mui/material";
import {
  Chat as ChatIcon,
  AccountTree as SchemaIcon,
  SwapHoriz as MigrateIcon,
  Build as ToolsIcon,
  History as HistoryIcon,
} from "@mui/icons-material";
import { useUiStore } from "@/store/uiStore";
import type { ActiveTab } from "@/types";

const DRAWER_WIDTH = 220;
const COLLAPSED_WIDTH = 56;

interface NavItem {
  tab:   ActiveTab;
  label: string;
  icon:  React.ReactNode;
}

const NAV_ITEMS: NavItem[] = [
  { tab: "chat",      label: "Chat",       icon: <ChatIcon /> },
  { tab: "schema",    label: "Schema",     icon: <SchemaIcon /> },
  { tab: "migration", label: "Migration",  icon: <MigrateIcon /> },
  { tab: "tools",     label: "Tools",      icon: <ToolsIcon /> },
  { tab: "history",   label: "History",    icon: <HistoryIcon /> },
];

export default function Sidebar() {
  const { sidebarOpen, activeTab, setActiveTab } = useUiStore();

  return (
    <Drawer
      variant="permanent"
      sx={{
        width: sidebarOpen ? DRAWER_WIDTH : COLLAPSED_WIDTH,
        flexShrink: 0,
        transition: "width 0.2s ease",
        "& .MuiDrawer-paper": {
          width: sidebarOpen ? DRAWER_WIDTH : COLLAPSED_WIDTH,
          overflowX: "hidden",
          transition: "width 0.2s ease",
          borderRight: "1px solid",
          borderColor: "divider",
          pt: "56px",   // below TopBar
          bgcolor: "background.paper",
        },
      }}
    >
      <Box sx={{ py: 1 }}>
        <List dense disablePadding>
          {NAV_ITEMS.map(item => (
            <ListItem key={item.tab} disablePadding>
              <Tooltip
                title={!sidebarOpen ? item.label : ""}
                placement="right"
              >
                <ListItemButton
                  selected={activeTab === item.tab}
                  onClick={() => setActiveTab(item.tab)}
                  sx={{
                    px: sidebarOpen ? 2 : 1.5,
                    py: 1,
                    borderRadius: 1,
                    mx: 0.5,
                    "& .MuiListItemIcon-root": { minWidth: sidebarOpen ? 36 : 0 },
                  }}
                >
                  <ListItemIcon
                    sx={{
                      color: activeTab === item.tab ? "primary.main" : "text.secondary",
                    }}
                  >
                    {item.icon}
                  </ListItemIcon>
                  {sidebarOpen && (
                    <ListItemText
                      primary={item.label}
                      primaryTypographyProps={{
                        fontSize: 14,
                        fontWeight: activeTab === item.tab ? 600 : 400,
                      }}
                    />
                  )}
                </ListItemButton>
              </Tooltip>
            </ListItem>
          ))}
        </List>
      </Box>
    </Drawer>
  );
}
