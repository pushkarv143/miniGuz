import type { Me, PermissionScope } from '../api/types';

/**
 * UI-only permission checks. Hiding a button is NOT authorization: the backend
 * re-checks every request. These just keep users from seeing things they cannot use.
 */

export function hasPermission(user: Me | null | undefined, permission: string): boolean {
  return !!user && user.permissions.includes(permission);
}

export function hasAnyPermission(user: Me | null | undefined, permissions: string[]): boolean {
  return permissions.some((p) => hasPermission(user, p));
}

export function hasAllPermissions(user: Me | null | undefined, permissions: string[]): boolean {
  return !!user && permissions.every((p) => hasPermission(user, p));
}

export function hasRole(user: Me | null | undefined, role: string): boolean {
  return !!user && user.roles.includes(role);
}

/** Scope of a permission ('ALL' unless narrowed), or null when not held. */
export function scopeOf(user: Me | null | undefined, permission: string): PermissionScope | null {
  if (!hasPermission(user, permission)) return null;
  return user!.scopes[permission] ?? 'ALL';
}

export function homePathFor(user: Me): string {
  return user.userType === 'BACK_OFFICE' ? '/admin/dashboard' : '/dashboard';
}

export function loginPathFor(area: 'customer' | 'admin'): string {
  return area === 'admin' ? '/admin/login' : '/login';
}

/** Where a user with a pending forced password change must go. */
export function passwordChangePathFor(user: Me): string {
  return user.userType === 'BACK_OFFICE' ? '/admin/account' : '/settings';
}
