import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { ApiError, api, getAccessToken, refreshSession, setAccessToken, setAuthLostHandler } from './client';

type Handler = (url: string, init: RequestInit) => Response | Promise<Response>;

function json(status: number, body: unknown): Response {
  return new Response(JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json' } });
}

const ok = (data: unknown) => json(200, { success: true, data });
const fail = (status: number, code: string) => json(status, { success: false, error: { code, message: code } });

let calls: { url: string; init: RequestInit }[];

function mockFetch(handler: Handler) {
  calls = [];
  vi.stubGlobal('fetch', vi.fn(async (url: string, init: RequestInit) => {
    calls.push({ url, init });
    return handler(url, init);
  }));
}

beforeEach(() => {
  setAccessToken(null);
  setAuthLostHandler(null);
});

afterEach(() => vi.unstubAllGlobals());

describe('api client', () => {
  it('sends the in-memory access token and unwraps data', async () => {
    mockFetch(() => ok({ id: 1 }));
    setAccessToken('access-1');
    await expect(api('/api/v1/auth/me')).resolves.toEqual({ id: 1 });
    expect((calls[0].init.headers as Record<string, string>).Authorization).toBe('Bearer access-1');
    expect(calls[0].init.credentials).toBe('include');
  });

  it('turns error envelopes into ApiError with the server code', async () => {
    mockFetch(() => fail(403, 'ACCESS_DENIED'));
    setAccessToken('t');
    await expect(api('/api/v1/admin/users')).rejects.toMatchObject({ status: 403, code: 'ACCESS_DENIED' });
    await expect(api('/api/v1/admin/users')).rejects.toBeInstanceOf(ApiError);
  });

  it('refreshes once on TOKEN_EXPIRED and retries with the new token', async () => {
    mockFetch((url, init) => {
      if (url.endsWith('/refresh')) return ok({ accessToken: 'access-2' });
      const auth = (init.headers as Record<string, string>).Authorization;
      return auth === 'Bearer access-2' ? ok('fresh') : fail(401, 'TOKEN_EXPIRED');
    });
    setAccessToken('access-1');
    await expect(api('/api/v1/auth/me')).resolves.toBe('fresh');
    expect(getAccessToken()).toBe('access-2');
    const refresh = calls.find((c) => c.url.endsWith('/refresh'))!;
    expect((refresh.init.headers as Record<string, string>)['X-CSRF-Protection']).toBe('1');
    expect(refresh.init.credentials).toBe('include');
  });

  it('shares one refresh between concurrent callers (refresh tokens rotate)', async () => {
    let refreshes = 0;
    mockFetch(async (url) => {
      if (url.endsWith('/refresh')) {
        refreshes++;
        await new Promise((r) => setTimeout(r, 10));
        return ok({ accessToken: 'new' });
      }
      return ok('x');
    });
    const [a, b, c] = await Promise.all([refreshSession(), refreshSession(), refreshSession()]);
    expect(refreshes).toBe(1);
    expect(a?.accessToken).toBe('new');
    expect(b).toBe(a);
    expect(c).toBe(a);
  });

  it('reports a lost session when refreshing fails', async () => {
    mockFetch((url) => (url.endsWith('/refresh') ? fail(401, 'REFRESH_TOKEN_INVALID') : fail(401, 'TOKEN_EXPIRED')));
    const lost = vi.fn();
    setAuthLostHandler(lost);
    setAccessToken('expired');
    await expect(api('/api/v1/auth/me')).rejects.toMatchObject({ code: 'TOKEN_EXPIRED' });
    expect(lost).toHaveBeenCalledOnce();
    expect(getAccessToken()).toBeNull();
  });

  it('drops the session immediately when it was revoked', async () => {
    mockFetch(() => fail(401, 'SESSION_REVOKED'));
    const lost = vi.fn();
    setAuthLostHandler(lost);
    setAccessToken('revoked');
    await expect(api('/api/v1/auth/me')).rejects.toMatchObject({ code: 'SESSION_REVOKED' });
    expect(lost).toHaveBeenCalledOnce();
    expect(calls.some((c) => c.url.endsWith('/refresh'))).toBe(false);
  });

  it('builds query strings without empty values', async () => {
    mockFetch(() => ok([]));
    await api('/api/v1/admin/users', { query: { page: 0, search: '', status: 'ACTIVE', roleId: undefined } });
    expect(calls[0].url).toBe('/api/v1/admin/users?page=0&status=ACTIVE');
  });
});
