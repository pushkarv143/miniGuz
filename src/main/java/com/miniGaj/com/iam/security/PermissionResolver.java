package com.miniGaj.com.iam.security;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.miniGaj.com.iam.entity.Role;
import com.miniGaj.com.iam.entity.RolePermission;
import com.miniGaj.com.iam.entity.UserPermission;
import com.miniGaj.com.iam.entity.UserRole;
import com.miniGaj.com.iam.enums.PermissionEffect;
import com.miniGaj.com.iam.enums.PermissionScope;
import com.miniGaj.com.iam.enums.RecordStatus;
import com.miniGaj.com.iam.repository.RolePermissionRepository;
import com.miniGaj.com.iam.repository.UserPermissionRepository;
import com.miniGaj.com.iam.repository.UserRoleRepository;

import lombok.RequiredArgsConstructor;

/**
 * Computes a user's effective permissions from the database.
 *
 * <p>Resolution, highest priority first:
 * <ol>
 * <li><b>User DENY</b> - removes the permission, whatever roles grant.</li>
 * <li><b>User ALLOW</b> - grants it; an explicit scope on the override replaces
 *     the role scope (so admins can widen or narrow), no scope keeps the role
 *     scope or falls back to ALL.</li>
 * <li><b>Role permissions</b> - union over the user's active roles; when several
 *     roles grant the same permission the widest scope wins.</li>
 * <li><b>Default</b> - anything not granted is denied.</li>
 * </ol>
 * Inactive roles and inactive permissions contribute nothing.
 */
@Service
@RequiredArgsConstructor
public class PermissionResolver {

	private final UserRoleRepository userRoleRepository;
	private final RolePermissionRepository rolePermissionRepository;
	private final UserPermissionRepository userPermissionRepository;

	@Transactional(readOnly = true)
	public EffectivePermissions resolve(Long userId) {
		List<Role> roles = userRoleRepository.findByUserIdWithRole(userId).stream()
				.map(UserRole::getRole)
				.filter(role -> role.getStatus() == RecordStatus.ACTIVE)
				.toList();

		TreeSet<String> roleNames = new TreeSet<>();
		Map<String, PermissionScope> granted = new HashMap<>();
		if (!roles.isEmpty()) {
			roles.forEach(role -> roleNames.add(role.getName()));
			for (RolePermission rp : rolePermissionRepository.findByRoleIdsWithPermission(
					roles.stream().map(Role::getId).toList())) {
				if (rp.getPermission().getStatus() == RecordStatus.ACTIVE) {
					granted.merge(rp.getPermission().getCode(), rp.getScope(), PermissionScope::widest);
				}
			}
		}

		Set<String> denied = new HashSet<>();
		for (UserPermission override : userPermissionRepository.findByUserIdWithPermission(userId)) {
			if (override.getPermission().getStatus() != RecordStatus.ACTIVE) {
				continue;
			}
			String code = override.getPermission().getCode();
			if (override.getEffect() == PermissionEffect.DENY) {
				denied.add(code);
			} else if (override.getScope() != null) {
				granted.put(code, override.getScope());
			} else {
				granted.putIfAbsent(code, PermissionScope.ALL);
			}
		}
		denied.forEach(granted::remove);

		// Sorted collections so API output is stable and readable.
		return new EffectivePermissions(Collections.unmodifiableSortedSet(roleNames),
				Collections.unmodifiableSortedMap(new TreeMap<>(granted)),
				Collections.unmodifiableSortedSet(new TreeSet<>(denied)));
	}
}
