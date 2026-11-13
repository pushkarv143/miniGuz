import { describe, expect, it } from 'vitest';
import { makeUser } from '../test/renderWithAuth';
import {
  hasAllPermissions, hasAnyPermission, hasPermission, hasRole, homePathFor, passwordChangePathFor, scopeOf,
} from './permissions';

describe('permission helpers', () => {
  const agent = makeUser({
    userType: 'BACK_OFFICE', roles: ['SALES_AGENT'],
    permissions: ['LEAD_VIEW', 'LEAD_CREATE', 'PROPERTY_VIEW'], scopes: { LEAD_VIEW: 'OWN' },
  });

  it('checks single, any and all permissions', () => {
    expect(hasPermission(agent, 'LEAD_VIEW')).toBe(true);
    expect(hasPermission(agent, 'LEAD_DELETE')).toBe(false);
    expect(hasAnyPermission(agent, ['LEAD_DELETE', 'LEAD_CREATE'])).toBe(true);
    expect(hasAnyPermission(agent, ['LEAD_DELETE', 'USER_VIEW'])).toBe(false);
    expect(hasAllPermissions(agent, ['LEAD_VIEW', 'LEAD_CREATE'])).toBe(true);
    expect(hasAllPermissions(agent, ['LEAD_VIEW', 'LEAD_DELETE'])).toBe(false);
    expect(hasRole(agent, 'SALES_AGENT')).toBe(true);
    expect(hasRole(agent, 'ADMIN')).toBe(false);
  });

  it('denies everything when signed out', () => {
    expect(hasPermission(null, 'PROPERTY_VIEW')).toBe(false);
    expect(hasAnyPermission(undefined, ['PROPERTY_VIEW'])).toBe(false);
    expect(hasAllPermissions(null, [])).toBe(false);
    expect(hasRole(null, 'CUSTOMER')).toBe(false);
  });

  it('reports scopes, defaulting to ALL', () => {
    expect(scopeOf(agent, 'LEAD_VIEW')).toBe('OWN');
    expect(scopeOf(agent, 'PROPERTY_VIEW')).toBe('ALL');
    expect(scopeOf(agent, 'USER_VIEW')).toBeNull();
  });

  it('sends each user type to its own area', () => {
    expect(homePathFor(agent)).toBe('/admin/dashboard');
    expect(homePathFor(makeUser())).toBe('/dashboard');
    expect(passwordChangePathFor(agent)).toBe('/admin/account');
    expect(passwordChangePathFor(makeUser())).toBe('/settings');
  });
});
