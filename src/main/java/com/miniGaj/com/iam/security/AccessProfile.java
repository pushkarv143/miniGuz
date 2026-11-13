package com.miniGaj.com.iam.security;

import java.util.Optional;

import com.miniGaj.com.iam.enums.UserType;

/** Everything authorization needs about a user, cached per user id. */
public record AccessProfile(Long userId, UserType userType, Long teamId, Long branchId,
		EffectivePermissions permissions) {

	public boolean has(String permissionCode) {
		return permissions.has(permissionCode);
	}

	public Optional<AccessScope> scopeOf(String permissionCode) {
		return permissions.scopeOf(permissionCode).map(scope -> new AccessScope(scope, userId, teamId, branchId));
	}
}
