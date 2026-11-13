import type { ApiEnvelope, AuthTokens } from './types';

/**
 * Thin fetch wrapper for the MiniGaj API.
 *
 * - The access token lives only in memory (never localStorage): an XSS cannot
 *   read it from storage, and it is gone when the tab closes.
 * - The refresh token is an HttpOnly cookie the browser sends to /api/v1/auth;
 *   a cookie-based refresh must add the X-CSRF-Protection header.
 * - On TOKEN_EXPIRED the request is retried once after a refresh. Refreshes are
 *   serialised (in this tab and across tabs via the Web Locks API) because the
 *   server rotates refresh tokens and treats a reused one as theft.
 */

export const API_BASE = (import.meta.env.VITE_API_BASE_URL as string | undefined) ?? '';
const CSRF_HEADER = 'X-CSRF-Protection';

export class ApiError extends Error {
  constructor(
    public readonly status: number,
    public readonly code: string,
    message: string,
    public readonly details?: unknown,
  ) {
    super(message);
    this.name = 'ApiError';
  }
}

let accessToken: string | null = null;
let onAuthLost: (() => void) | null = null;
let refreshInFlight: Promise<AuthTokens | null> | null = null;

export function setAccessToken(token: string | null): void {
  accessToken = token;
}

export function getAccessToken(): string | null {
  return accessToken;
}

/** Called when the session is gone for good (refresh failed / revoked). */
export function setAuthLostHandler(handler: (() => void) | null): void {
  onAuthLost = handler;
}

/**
 * Exchanges the refresh cookie for a new access token. Concurrent callers share
 * one request; other tabs wait for the lock and then use the already-rotated cookie.
 * Resolves to null when there is no valid session.
 */
export function refreshSession(): Promise<AuthTokens | null> {
  if (!refreshInFlight) {
    const doRefresh = async (): Promise<AuthTokens | null> => {
      const response = await fetch(`${API_BASE}/api/v1/auth/refresh`, {
        method: 'POST',
        credentials: 'include',
        headers: { [CSRF_HEADER]: '1' },
      });
      if (!response.ok) {
        setAccessToken(null);
        return null;
      }
      const body = (await response.json()) as ApiEnvelope<AuthTokens>;
      setAccessToken(body.data?.accessToken ?? null);
      return body.data ?? null;
    };
    const locks = typeof navigator !== 'undefined' ? navigator.locks : undefined;
    const run = locks ? () => locks.request('minigaj-refresh', doRefresh) : doRefresh;
    refreshInFlight = run().finally(() => {
      refreshInFlight = null;
    });
  }
  return refreshInFlight;
}

export interface RequestOptions {
  method?: 'GET' | 'POST' | 'PUT' | 'PATCH' | 'DELETE';
  body?: unknown;
  query?: Record<string, string | number | boolean | null | undefined>;
  /** Skip the refresh-and-retry dance (used by auth endpoints themselves). */
  noRetry?: boolean;
  /** Extra headers, e.g. Idempotency-Key. */
  headers?: Record<string, string>;
}

/**
 * Downloads a protected file (KYC documents need the bearer token, so a plain link
 * cannot work) and hands it to the browser.
 */
export async function downloadFile(path: string, fallbackName: string): Promise<void> {
  let response = await fetch(`${API_BASE}${path}`, {
    headers: accessToken ? { Authorization: `Bearer ${accessToken}` } : {}, credentials: 'include' });
  if (response.status === 401 && (await refreshSession())) {
    response = await fetch(`${API_BASE}${path}`, {
      headers: accessToken ? { Authorization: `Bearer ${accessToken}` } : {}, credentials: 'include' });
  }
  if (!response.ok) {
    throw new ApiError(response.status, `HTTP_${response.status}`, 'Download failed');
  }
  const url = URL.createObjectURL(await response.blob());
  const link = document.createElement('a');
  link.href = url;
  link.download = fallbackName;
  link.click();
  URL.revokeObjectURL(url);
}

/** Fetches a protected file (plot photos for staff, inspection photos) as a blob: URL for <img>. */
export async function fetchBlobUrl(path: string): Promise<string> {
  const get = () => fetch(`${API_BASE}${path}`, {
    headers: accessToken ? { Authorization: `Bearer ${accessToken}` } : {}, credentials: 'include' });
  let response = await get();
  if (response.status === 401 && (await refreshSession())) response = await get();
  if (!response.ok) throw new ApiError(response.status, `HTTP_${response.status}`, 'Could not load the file');
  return URL.createObjectURL(await response.blob());
}

export async function api<T>(path: string, options: RequestOptions = {}): Promise<T> {
  const response = await send(path, options);
  if (response.status === 401 && !options.noRetry && accessToken) {
    const code = await peekErrorCode(response.clone());
    if (code === 'TOKEN_EXPIRED') {
      const refreshed = await refreshSession();
      if (refreshed) {
        return parse<T>(await send(path, options));
      }
      onAuthLost?.();
    } else if (code === 'SESSION_REVOKED' || code === 'TOKEN_INVALID') {
      setAccessToken(null);
      onAuthLost?.();
    }
  }
  return parse<T>(response);
}

function buildUrl(path: string, query?: RequestOptions['query']): string {
  const url = `${API_BASE}${path}`;
  if (!query) return url;
  const params = new URLSearchParams();
  Object.entries(query).forEach(([key, value]) => {
    if (value !== undefined && value !== null && value !== '') params.set(key, String(value));
  });
  const qs = params.toString();
  return qs ? `${url}?${qs}` : url;
}

function send(path: string, options: RequestOptions): Promise<Response> {
  const headers: Record<string, string> = { Accept: 'application/json', ...options.headers };
  const multipart = typeof FormData !== 'undefined' && options.body instanceof FormData;
  // FormData sets its own multipart Content-Type (with the boundary).
  if (options.body !== undefined && !multipart) headers['Content-Type'] = 'application/json';
  if (accessToken) headers.Authorization = `Bearer ${accessToken}`;
  return fetch(buildUrl(path, options.query), {
    method: options.method ?? 'GET',
    headers,
    credentials: 'include',
    body: options.body === undefined ? undefined : multipart ? (options.body as FormData) : JSON.stringify(options.body),
  });
}

async function peekErrorCode(response: Response): Promise<string | undefined> {
  try {
    return ((await response.json()) as ApiEnvelope<unknown>).error?.code;
  } catch {
    return undefined;
  }
}

async function parse<T>(response: Response): Promise<T> {
  let body: ApiEnvelope<T> | undefined;
  try {
    body = (await response.json()) as ApiEnvelope<T>;
  } catch {
    body = undefined;
  }
  if (!response.ok || !body || body.success === false) {
    throw new ApiError(
      response.status,
      body?.error?.code ?? `HTTP_${response.status}`,
      body?.error?.message ?? response.statusText ?? 'Request failed',
      body?.error?.details,
    );
  }
  return (body.data ?? (body.message as unknown)) as T;
}
