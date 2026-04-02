import apiClient from "./client";
import type { SavedQuery, SavedQueryRequest } from "@/types";

const BASE = "/history/saved";

/** List all saved queries, optionally filtered by tag */
export const listSavedQueries = (tag?: string) =>
  apiClient
    .get<SavedQuery[]>(BASE, { params: tag ? { tag } : undefined })
    .then((r) => r.data);

/** Get a single saved query by id */
export const getSavedQuery = (id: number) =>
  apiClient.get<SavedQuery>(`${BASE}/${id}`).then((r) => r.data);

/** Save a new query */
export const createSavedQuery = (request: SavedQueryRequest) =>
  apiClient.post<SavedQuery>(BASE, request).then((r) => r.data);

/** Update name / description / tags */
export const updateSavedQuery = (id: number, patch: Partial<SavedQueryRequest>) =>
  apiClient.put<SavedQuery>(`${BASE}/${id}`, patch).then((r) => r.data);

/** Delete a saved query */
export const deleteSavedQuery = (id: number) =>
  apiClient.delete(`${BASE}/${id}`);

/** Increment usage counter when a saved query is re-run */
export const incrementUsage = (id: number) =>
  apiClient.post<SavedQuery>(`${BASE}/${id}/run`).then((r) => r.data);
