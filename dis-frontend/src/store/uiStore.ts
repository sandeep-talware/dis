/**
 * UI store — manages transient UI state: sidebar visibility, active tab, theme.
 */
import { create } from "zustand";
import { persist, createJSONStorage } from "zustand/middleware";
import type { ActiveTab, ThemeMode } from "@/types";

interface UiState {
  sidebarOpen: boolean;
  activeTab:   ActiveTab;
  themeMode:   ThemeMode;

  // Actions
  toggleSidebar:   () => void;
  setSidebarOpen:  (open: boolean) => void;
  setActiveTab:    (tab: ActiveTab) => void;
  setThemeMode:    (mode: ThemeMode) => void;
  toggleTheme:     () => void;
}

export const useUiStore = create<UiState>()(
  persist(
    (set) => ({
      sidebarOpen: true,
      activeTab:   "chat",
      themeMode:   "dark",

      toggleSidebar:  () => set(s => ({ sidebarOpen: !s.sidebarOpen })),
      setSidebarOpen: (open) => set({ sidebarOpen: open }),
      setActiveTab:   (tab) => set({ activeTab: tab }),
      setThemeMode:   (mode) => set({ themeMode: mode }),
      toggleTheme:    () => set(s => ({ themeMode: s.themeMode === "dark" ? "light" : "dark" })),
    }),
    {
      name:    "dis-ui",
      storage: createJSONStorage(() => localStorage),
    }
  )
);
