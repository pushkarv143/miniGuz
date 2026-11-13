import type { ReactNode } from 'react';
import { Navigate, Outlet, useLocation } from 'react-router-dom';
import type { UserType } from '../api/types';
import { ForbiddenPage } from '../components/ErrorPages';
import { Spinner } from '../components/ui';
import { useAuth } from './AuthContext';
import { homePathFor, loginPathFor, passwordChangePathFor } from './permissions';

/**
 * Route guards decide what the UI shows. They are a convenience, not security:
 * the backend independently checks every API call.
 */

/** Login / register pages: signed-in users are sent to their home instead. */
export function PublicRoute({ children }: { children?: ReactNode }) {
  const { status, user } = useAuth();
  if (status === 'loading') return <Spinner />;
  if (status === 'authenticated' && user) return <Navigate to={homePathFor(user)} replace />;
  return <>{children ?? <Outlet />}</>;
}

/**
 * Requires a signed-in user (optionally of a given type). Anonymous users go to
 * the matching login page and come back afterwards; the wrong user type gets 403.
 */
export function AuthenticatedRoute({ userType, children }: { userType?: UserType; children?: ReactNode }) {
  const { status, user } = useAuth();
  const location = useLocation();
  if (status === 'loading') return <Spinner />;
  if (status !== 'authenticated' || !user) {
    const area = userType === 'BACK_OFFICE' || location.pathname.startsWith('/admin') ? 'admin' : 'customer';
    return <Navigate to={loginPathFor(area)} replace state={{ from: location.pathname + location.search }} />;
  }
  if (userType && user.userType !== userType) {
    return <ForbiddenPage message="This area is not available for your account type." />;
  }
  const changePath = passwordChangePathFor(user);
  if (user.forcePasswordChange && location.pathname !== changePath) {
    return <Navigate to={changePath} replace state={{ forced: true }} />;
  }
  return <>{children ?? <Outlet />}</>;
}

/** Requires at least one of the roles. Prefer {@link PermissionRoute}: roles are data, permissions are the contract. */
export function RoleRoute({ anyOf, children }: { anyOf: string[]; children?: ReactNode }) {
  const { user } = useAuth();
  if (!user || !anyOf.some((role) => user.roles.includes(role))) return <ForbiddenPage />;
  return <>{children ?? <Outlet />}</>;
}

/** Requires a permission, or any / all of a set. */
export function PermissionRoute({ permission, anyOf, allOf, children }: {
  permission?: string; anyOf?: string[]; allOf?: string[]; children?: ReactNode;
}) {
  const auth = useAuth();
  const allowed = (!permission || auth.hasPermission(permission))
    && (!anyOf || auth.hasAnyPermission(anyOf))
    && (!allOf || auth.hasAllPermissions(allOf));
  if (!allowed) return <ForbiddenPage />;
  return <>{children ?? <Outlet />}</>;
}
