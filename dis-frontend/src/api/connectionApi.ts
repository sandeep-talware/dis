import apiClient from "./client";
import type { ConnectionProfileSummary, ConnectionTestResult } from "@/types";

const BASE = "/connections";

/** List all YAML connection profile filenames */
export const listFiles = () =>
  apiClient.get<string[]>(`${BASE}/files`).then(r => r.data);

/** List profiles in a specific file */
export const listProfilesInFile = (fileName: string) =>
  apiClient.get<ConnectionProfileSummary[]>(`${BASE}/files/${encodeURIComponent(fileName)}`).then(r => r.data);

/** List all profiles across all files */
export const listAllProfiles = () =>
  apiClient.get<ConnectionProfileSummary[]>(BASE).then(r => r.data);

/** Activate a profile for a session */
export const activateProfile = (sessionId: string, profileId: string) =>
  apiClient.post<{ status: string; sessionId: string; profile: ConnectionProfileSummary }>(
    `${BASE}/activate`, { sessionId, profileId }
  ).then(r => r.data);

/** Get the active profile for a session */
export const getActiveProfile = (sessionId: string) =>
  apiClient.get<ConnectionProfileSummary>(`${BASE}/active/${encodeURIComponent(sessionId)}`).then(r => r.data);

/** Test a connection profile */
export const testConnection = (profileId: string) =>
  apiClient.post<ConnectionTestResult>(`${BASE}/test`, { profileId }).then(r => r.data);

/** Hot-reload all profile files */
export const refreshProfiles = () =>
  apiClient.post<{ status: string; totalProfiles: number; files: string[] }>(`${BASE}/refresh`).then(r => r.data);
