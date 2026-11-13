import { render } from '@testing-library/react';
import type { ReactElement } from 'react';
import { MemoryRouter } from 'react-router-dom';
import { vi } from 'vitest';
import type { Me } from '../api/types';
import { AuthContext, type AuthContextValue, type AuthStatus } from '../auth/AuthContext';
import { hasAllPermissions, hasAnyPermission, hasPermission, hasRole } from '../auth/permissions';

export function makeUser(overrides: Partial<Me> = {}): Me {
  return {
    id: 1, firstName: 'Test', lastName: 'User', email: 'test@example.com', phone: null,
    userType: 'CUSTOMER', status: 'ACTIVE', emailVerified: true, phoneVerified: false, forcePasswordChange: false,
    lastLoginAt: null,
    roles: ['CUSTOMER'], permissions: ['PROPERTY_VIEW'], scopes: {},
    ...overrides,
  };
}

export function fakeAuth(user: Me | null, status: AuthStatus = user ? 'authenticated' : 'anonymous'): AuthContextValue {
  return {
    status,
    user,
    login: vi.fn(),
    loginWithTokens: vi.fn(),
    logout: vi.fn().mockResolvedValue(undefined),
    reloadUser: vi.fn().mockResolvedValue(user),
    hasPermission: (p) => hasPermission(user, p),
    hasAnyPermission: (ps) => hasAnyPermission(user, ps),
    hasAllPermissions: (ps) => hasAllPermissions(user, ps),
    hasRole: (r) => hasRole(user, r),
  };
}

/** Renders `ui` at `route` as `user` (null = anonymous). */
export function renderWithAuth(ui: ReactElement, { user = null as Me | null, route = '/', auth }: {
  user?: Me | null; route?: string; auth?: AuthContextValue;
} = {}) {
  const value = auth ?? fakeAuth(user);
  return {
    auth: value,
    ...render(
      <AuthContext.Provider value={value}>
        <MemoryRouter initialEntries={[route]} future={{ v7_startTransition: true, v7_relativeSplatPath: true }}>{ui}</MemoryRouter>
      </AuthContext.Provider>,
    ),
  };
}
