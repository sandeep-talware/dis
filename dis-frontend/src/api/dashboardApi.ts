import apiClient from "./client";
import type { ConnectionTestResult } from "@/types";

export interface DashboardStats {
  activeConnections: number;
  queriesToday:      number;
  savedQueries:      number;
  migrationsRun:     number;
}

export interface RecentQuery {
  id:             number;
  query:          string;
  connectionId:   string;
  connectionName: string;
  status:         string;
  durationMs:     number;
  timestamp:      string;
}

export interface ConnectionHealth {
  profileId:   string;
  name:        string;
  type:        string;
  host:        string;
  healthy:     boolean | null;   // null = not yet tested
  latencyMs:   number | null;
  lastChecked: string | null;
}

/** Summary stats for the dashboard overview */
export const getStats = () =>
  apiClient.get<DashboardStats>("/dashboard/stats").then((r) => r.data);

/** Last N queries across all connections */
export const getRecentQueries = (limit = 10) =>
  apiClient
    .get<RecentQuery[]>("/history", { params: { limit, page: 0 } })
    .then((r) => r.data);

/** Connection health across all registered profiles */
export const getConnectionHealth = () =>
  apiClient.get<ConnectionHealth[]>("/connections/health").then((r) => r.data);
