import { createContext, useCallback, useContext, useEffect, useMemo, useState, type ReactNode } from 'react';
import { refreshSession, setAccessToken, setAuthLostHandler } from '../api/client';
import { authApi } from '../api/endpoints';
import type { AuthTokens, Me } from '../api/types';
import { hasAllPermissions, hasAnyPermission, hasPermission, hasRole } from './permissions';

export type AuthStatus = 'loading' | 'authenticated' | 'anonymous';

export interface AuthContextValue {
  status: AuthStatus;
  user: Me | null;
  login: (kind: 'customer' | 'backoffice', email: string, password: string) => Promise<Me>;
  /** For flows that already obtained tokens (Google sign-in). */
  loginWithTokens: (tokens: AuthTokens) => Promise<Me>;
  logout: () => Promise<void>;
  reloadUser: () => Promise<Me | null>;
  hasPermission: (permission: string) => boolean;
  hasAnyPermission: (permissions: string[]) => boolean;
  hasAllPermissions: (permissions: string[]) => boolean;
  hasRole: (role: string) => boolean;
}

export const AuthContext = createContext<AuthContextValue | null>(null);

export function useAuth(): AuthContextValue {
  const value = useContext(AuthContext);
  if (!value) throw new Error('useAuth must be used inside <AuthProvider>');
  return value;
}

export function AuthProvider({ children }: { children: ReactNode }) {
  const [status, setStatus] = useState<AuthStatus>('loading');
  const [user, setUser] = useState<Me | null>(null);

  const becomeAnonymous = useCallback(() => {
    setAccessToken(null);
    setUser(null);
    setStatus('anonymous');
  }, []);

  const loadUser = useCallback(async (): Promise<Me> => {
    const me = await authApi.me();
    setUser(me);
    setStatus('authenticated');
    return me;
  }, []);

  // On page load: the access token is only in memory, so restore the session
  // from the HttpOnly refresh cookie (if there is one).
  useEffect(() => {
    setAuthLostHandler(becomeAnonymous);
    let cancelled = false;
    refreshSession()
      .then((tokens) => (tokens ? loadUser() : Promise.reject(new Error('no session'))))
      .catch(() => {
        if (!cancelled) becomeAnonymous();
      });
    return () => {
      cancelled = true;
      setAuthLostHandler(null);
    };
  }, [becomeAnonymous, loadUser]);

  const loginWithTokens = useCallback(async (tokens: AuthTokens) => {
    setAccessToken(tokens.accessToken);
    return loadUser();
  }, [loadUser]);

  const login = useCallback(async (kind: 'customer' | 'backoffice', email: string, password: string) => {
    const tokens = await authApi.login(kind, { email, password, deviceName: browserName() });
    return loginWithTokens(tokens);
  }, [loginWithTokens]);

  const logout = useCallback(async () => {
    try {
      await authApi.logout();
    } finally {
      becomeAnonymous();
    }
  }, [becomeAnonymous]);

  const reloadUser = useCallback(async () => {
    try {
      return await loadUser();
    } catch {
      becomeAnonymous();
      return null;
    }
  }, [loadUser, becomeAnonymous]);

  const value = useMemo<AuthContextValue>(() => ({
    status,
    user,
    login,
    loginWithTokens,
    logout,
    reloadUser,
    hasPermission: (p) => hasPermission(user, p),
    hasAnyPermission: (ps) => hasAnyPermission(user, ps),
    hasAllPermissions: (ps) => hasAllPermissions(user, ps),
    hasRole: (r) => hasRole(user, r),
  }), [status, user, login, loginWithTokens, logout, reloadUser]);

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

export function browserName(): string {
  const ua = typeof navigator !== 'undefined' ? navigator.userAgent : '';
  const browser = /Edg\//.test(ua) ? 'Edge' : /Firefox\//.test(ua) ? 'Firefox' : /Chrome\//.test(ua) ? 'Chrome'
    : /Safari\//.test(ua) ? 'Safari' : 'Browser';
  const os = /Windows/.test(ua) ? 'Windows' : /Android/.test(ua) ? 'Android' : /iPhone|iPad/.test(ua) ? 'iOS'
    : /Mac OS X/.test(ua) ? 'macOS' : /Linux/.test(ua) ? 'Linux' : '';
  return os ? `${browser} - ${os}` : browser;
}
