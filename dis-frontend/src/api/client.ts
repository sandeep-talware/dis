/**
 * Axios HTTP client configured for the DIS backend.
 *
 * Features:
 * - Base URL: /api (proxied to localhost:8080 in dev via Vite proxy)
 * - Request timeout: 30 seconds
 * - Request interceptor: attaches session ID header
 * - Response interceptor: normalises API errors into ApiError shape
 * - Automatic retry is handled by React Query — not duplicated here
 */
import axios, { AxiosError, AxiosResponse, InternalAxiosRequestConfig } from 'axios';
import type { ApiError } from '@/types';
import { sessionStore } from '@/store/sessionStore';

// ── Instance ──────────────────────────────────────────────────────────────────

export const apiClient = axios.create({
  baseURL: '/api',
  timeout: 30_000,
  headers: {
    'Content-Type': 'application/json',
    'Accept':       'application/json',
  },
});

// ── Request Interceptor ───────────────────────────────────────────────────────

apiClient.interceptors.request.use(
  (config: InternalAxiosRequestConfig) => {
    // Attach the client session ID so the backend can track conversation context
    const { sessionId } = sessionStore.getState();
    if (sessionId) {
      config.headers['X-Session-Id'] = sessionId;
    }
    return config;
  },
  (error: unknown) => Promise.reject(error)
);

// ── Response Interceptor ──────────────────────────────────────────────────────

apiClient.interceptors.response.use(
  (response: AxiosResponse) => response,
  (error: AxiosError<ApiError>) => {
    // Normalise API errors — always reject with a consistent ApiError object
    if (error.response) {
      const apiError: ApiError = error.response.data ?? {
        timestamp: new Date().toISOString(),
        status:    error.response.status,
        error:     'UNKNOWN_ERROR',
        message:   error.message,
        path:      error.config?.url ?? '',
        traceId:   '',
      };
      return Promise.reject(apiError);
    }

    // Network error (no response)
    const networkError: ApiError = {
      timestamp: new Date().toISOString(),
      status:    0,
      error:     'NETWORK_ERROR',
      message:   error.code === 'ECONNABORTED'
        ? 'Request timed out. The server may be busy — please try again.'
        : 'Cannot connect to the DIS server. Check that the backend is running on port 8080.',
      path:      error.config?.url ?? '',
      traceId:   '',
    };
    return Promise.reject(networkError);
  }
);

// ── SSE Helper ────────────────────────────────────────────────────────────────

/**
 * Opens a Server-Sent Events connection to the given path.
 *
 * @param path      SSE endpoint path (e.g. /migration/jobId/stream)
 * @param onEvent   called for each named event received
 * @param onError   called when the connection encounters an error
 * @returns cleanup function — call it to close the EventSource
 */
export function createSseConnection(
  path: string,
  onEvent: (eventName: string, data: unknown) => void,
  onError?: (error: Event) => void
): () => void {
  const url = `/api${path}`;
  const source = new EventSource(url);

  source.addEventListener('progress', (e: MessageEvent) => {
    try {
      onEvent('progress', JSON.parse(e.data as string));
    } catch {
      onEvent('progress', e.data);
    }
  });

  source.addEventListener('complete', (e: MessageEvent) => {
    try {
      onEvent('complete', JSON.parse(e.data as string));
    } catch {
      onEvent('complete', e.data);
    }
    source.close();
  });

  source.addEventListener('error', (e: MessageEvent) => {
    onEvent('error', e.data);
  });

  source.onerror = (e: Event) => {
    onError?.(e);
    source.close();
  };

  return () => source.close();
}

export default apiClient;
