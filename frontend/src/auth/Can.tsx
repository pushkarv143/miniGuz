import type { ReactNode } from 'react';
import { useAuth } from './AuthContext';

/**
 * Renders children only when the user holds the permission(s).
 * <pre>
 *   <Can permission="PROPERTY_CREATE"><button>Add property</button></Can>
 *   <Can anyOf={['REPORT_VIEW', 'REPORT_EXPORT']}>...</Can>
 * </pre>
 * UI only - the API still enforces the rule.
 */
export function Can({ permission, anyOf, allOf, fallback = null, children }: {
  permission?: string;
  anyOf?: string[];
  allOf?: string[];
  fallback?: ReactNode;
  children: ReactNode;
}) {
  const auth = useAuth();
  const allowed = (!permission || auth.hasPermission(permission))
    && (!anyOf || auth.hasAnyPermission(anyOf))
    && (!allOf || auth.hasAllPermissions(allOf));
  return <>{allowed ? children : fallback}</>;
}
