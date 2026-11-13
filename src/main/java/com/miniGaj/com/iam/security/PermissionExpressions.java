package com.miniGaj.com.iam.security;

import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;

/**
 * Exposed to method-security expressions as {@code @authz}:
 * <pre>
 *   &#64;PreAuthorize("@authz.has('REPORT_VIEW')")
 *   &#64;PreAuthorize("@authz.hasAll('LEAD_VIEW', 'LEAD_ASSIGN')")
 *   &#64;PreAuthorize("@authz.hasAny('REPORT_VIEW', 'REPORT_EXPORT')")
 * </pre>
 * Prefer {@link RequirePermission} for the common single-permission case.
 */
@Component("authz")
@RequiredArgsConstructor
public class PermissionExpressions {

	private final AuthorizationService authorizationService;

	public boolean has(String permissionCode) {
		return authorizationService.checkCurrentUser(permissionCode);
	}

	public boolean hasAll(String... permissionCodes) {
		return authorizationService.checkCurrentUser(permissionCodes);
	}

	public boolean hasAny(String... permissionCodes) {
		return authorizationService.checkCurrentUserAny(permissionCodes);
	}
}
