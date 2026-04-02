import apiClient, { createSseConnection } from "./client";
import type {
  MigrationPlanRequest, MigrationProgress, MigrationReport,
  ValidationResult, MigrationPlan
} from "@/types";

// Note: MigrationPlan is the server response type after planning
type PlanResponse = { plan: MigrationPlanRequest & { jobId: string }; validation: ValidationResult; ready: boolean };
type StartResponse = { jobId: string; status: string; message: string };

const BASE = "/migration";

export const createPlan = (request: MigrationPlanRequest) =>
  apiClient.post<PlanResponse>(`${BASE}/plan`, request).then(r => r.data);

export const validatePlan = (request: MigrationPlanRequest) =>
  apiClient.post<ValidationResult>(`${BASE}/validate`, request).then(r => r.data);

export const startMigration = (request: MigrationPlanRequest) =>
  apiClient.post<StartResponse>(`${BASE}/start`, request).then(r => r.data);

export const getProgress = (jobId: string) =>
  apiClient.get<MigrationProgress>(`${BASE}/${encodeURIComponent(jobId)}/progress`).then(r => r.data);

export const getReport = (jobId: string) =>
  apiClient.get<MigrationReport>(`${BASE}/${encodeURIComponent(jobId)}/report`).then(r => r.data);

export const cancelMigration = (jobId: string) =>
  apiClient.post<{ status: string; jobId: string }>(`${BASE}/${encodeURIComponent(jobId)}/cancel`).then(r => r.data);

export const listJobs = () =>
  apiClient.get<unknown[]>(`${BASE}/jobs`).then(r => r.data);

/** Subscribe to SSE progress stream. Returns a cleanup function. */
export const subscribeMigrationStream = (
  jobId: string,
  onProgress: (progress: MigrationProgress) => void,
  onComplete: (progress: MigrationProgress) => void,
  onError?: (error: Event) => void
) => {
  return createSseConnection(
    `/migration/${jobId}/stream`,
    (eventName, data) => {
      if (eventName === "progress") onProgress(data as MigrationProgress);
      if (eventName === "complete") onComplete(data as MigrationProgress);
    },
    onError
  );
};
