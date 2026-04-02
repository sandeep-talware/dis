/**
 * Connection store — tracks available profiles and the active connection.
 */
import { create } from "zustand";
import { persist, createJSONStorage } from "zustand/middleware";
import type { ConnectionProfileSummary } from "@/types";

interface ConnectionState {
  activeConnectionId: string | null;
  availableConnections: ConnectionProfileSummary[];
  availableFiles: string[];
  activeFile: string | null;

  // Actions
  setActiveConnectionId:   (id: string | null) => void;
  setAvailableConnections: (conns: ConnectionProfileSummary[]) => void;
  setAvailableFiles:       (files: string[]) => void;
  setActiveFile:           (file: string | null) => void;
  clearConnection:         () => void;
}

export const useConnectionStore = create<ConnectionState>()(
  persist(
    (set) => ({
      activeConnectionId:   null,
      availableConnections: [],
      availableFiles:       [],
      activeFile:           null,

      setActiveConnectionId:   (id) => set({ activeConnectionId: id }),
      setAvailableConnections: (conns) => set({ availableConnections: conns }),
      setAvailableFiles:       (files) => set({ availableFiles: files }),
      setActiveFile:           (file) => set({ activeFile: file }),
      clearConnection:         () => set({ activeConnectionId: null }),
    }),
    {
      name:    "dis-connection",
      storage: createJSONStorage(() => localStorage),
      partialize: (state) => ({
        activeConnectionId: state.activeConnectionId,
        activeFile:         state.activeFile,
      }),
    }
  )
);
