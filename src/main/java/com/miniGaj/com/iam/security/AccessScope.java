package com.miniGaj.com.iam.security;

import java.util.Objects;

import com.miniGaj.com.iam.enums.PermissionScope;

/**
 * How far one granted permission reaches for a given user. Used two ways:
 * {@link #covers} to check a single record, and the fields directly to build
 * list queries ("where owner = :userId", "where team = :teamId", ...).
 *
 * <p>Wider scopes include narrower ones: a TEAM grant still covers the user's
 * own records, a BRANCH grant covers the team and own records, and so on.
 */
public record AccessScope(PermissionScope scope, Long userId, Long teamId, Long branchId) {

	public boolean covers(ResourceRef resource) {
		if (scope == PermissionScope.ALL) {
			return true;
		}
		if (resource.ownerUserId() != null && Objects.equals(resource.ownerUserId(), userId)) {
			return true;
		}
		if (scope.compareTo(PermissionScope.TEAM) >= 0 && teamId != null && teamId.equals(resource.teamId())) {
			return true;
		}
		return scope.compareTo(PermissionScope.BRANCH) >= 0 && branchId != null && branchId.equals(resource.branchId());
	}
}
