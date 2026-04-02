/**
 * Session store — manages sessionId persisted in sessionStorage.
 * The sessionId is auto-generated on first load and reused for the browser tab's lifetime.
 * It identifies the user's conversation context on the server.
 */
import { create } from "zustand";
import { persist, createJSONStorage } from "zustand/middleware";
import { v4 as uuidv4 } from "uuid";
import type { ConversationMessage } from "@/types";

interface SessionState {
  sessionId: string;
  messages:  ConversationMessage[];
  // Actions
  addMessage:     (message: ConversationMessage) => void;
  clearMessages:  () => void;
  resetSession:   () => void;
}

export const sessionStore = create<SessionState>()(
  persist(
    (set) => ({
      sessionId: uuidv4(),
      messages:  [],

      addMessage: (message) =>
        set(state => ({ messages: [...state.messages, message] })),

      clearMessages: () => set({ messages: [] }),

      resetSession: () =>
        set({ sessionId: uuidv4(), messages: [] }),
    }),
    {
      name:    "dis-session",
      storage: createJSONStorage(() => sessionStorage),
      // Only persist the sessionId — messages come from server history
      partialize: (state) => ({ sessionId: state.sessionId }),
    }
  )
);

export const useSessionStore = sessionStore;
