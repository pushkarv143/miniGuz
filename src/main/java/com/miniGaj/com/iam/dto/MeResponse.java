package com.miniGaj.com.iam.dto;

import java.time.Instant;
import java.util.Map;
import java.util.Set;

import com.miniGaj.com.iam.enums.PermissionScope;
import com.miniGaj.com.iam.enums.UserStatus;
import com.miniGaj.com.iam.enums.UserType;

/**
 * The caller's identity and resolved access. Frontends use this for UI
 * decisions only; the backend re-checks every request.
 */
public record MeResponse(
		Long id,
		String firstName,
		String lastName,
		String email,
		String phone,
		UserType userType,
		UserStatus status,
		boolean emailVerified,
		boolean phoneVerified,
		boolean forcePasswordChange,
		Instant lastLoginAt,
		Set<String> roles,
		Set<String> permissions,
		/** Permission code -> scope, for permissions narrower than ALL. */
		Map<String, PermissionScope> scopes) {
}
