import apiClient from "./client";
import type { QueryResponse, ConversationMessage } from "@/types";

const BASE = "/query";

/** Execute a natural-language query through the full AI pipeline */
export const executeQuery = (sessionId: string, query: string, connectionId?: string) =>
  apiClient.post<QueryResponse>(BASE, { sessionId, query, connectionId }).then(r => r.data);

/** Get conversation history for a session */
export const getHistory = (sessionId: string) =>
  apiClient.get<ConversationMessage[]>(`${BASE}/history/${encodeURIComponent(sessionId)}`).then(r => r.data);

/** Clear conversation history for a session */
export const clearHistory = (sessionId: string) =>
  apiClient.delete(`${BASE}/history/${encodeURIComponent(sessionId)}`);

/** Get follow-up suggestions for a session */
export const getSuggestions = (sessionId: string) =>
  apiClient.get<string[]>(`${BASE}/suggestions`, { params: { sessionId } }).then(r => r.data);

/** Get autocomplete suggestions as user types */
export const getAutocomplete = (sessionId: string, partial: string) =>
  apiClient.get<string[]>(`${BASE}/autocomplete`, { params: { sessionId, partial } }).then(r => r.data);
