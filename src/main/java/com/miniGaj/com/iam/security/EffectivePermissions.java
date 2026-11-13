package com.miniGaj.com.iam.security;

import java.util.Map;
import java.util.Optional;
import java.util.Set;

import com.miniGaj.com.iam.enums.PermissionScope;

/**
 * A user's resolved access: what they can do and how widely.
 * {@code granted} never contains a denied code.
 */
public record EffectivePermissions(Set<String> roles, Map<String, PermissionScope> granted, Set<String> denied) {

	public boolean has(String permissionCode) {
		return granted.containsKey(permissionCode);
	}

	public Optional<PermissionScope> scopeOf(String permissionCode) {
		return Optional.ofNullable(granted.get(permissionCode));
	}
}
