package com.miniGaj.com.iam.admin.service;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.miniGaj.com.iam.admin.dto.RoleAdminDtos.CreateRoleRequest;
import com.miniGaj.com.iam.admin.dto.RoleAdminDtos.RolePermissionView;
import com.miniGaj.com.iam.admin.dto.RoleAdminDtos.RoleView;
import com.miniGaj.com.iam.admin.dto.RoleAdminDtos.ScopedPermission;
import com.miniGaj.com.iam.admin.dto.RoleAdminDtos.UpdateRoleRequest;
import com.miniGaj.com.iam.entity.Permission;
import com.miniGaj.com.iam.entity.Role;
import com.miniGaj.com.iam.entity.RolePermission;
import com.miniGaj.com.iam.enums.AuditAction;
import com.miniGaj.com.iam.enums.PermissionScope;
import com.miniGaj.com.iam.enums.RecordStatus;
import com.miniGaj.com.iam.enums.UserType;
import com.miniGaj.com.iam.exception.ApiException;
import com.miniGaj.com.iam.exception.ErrorCode;
import com.miniGaj.com.iam.repository.PermissionRepository;
import com.miniGaj.com.iam.repository.RolePermissionRepository;
import com.miniGaj.com.iam.repository.RoleRepository;
import com.miniGaj.com.iam.repository.UserRoleRepository;
import com.miniGaj.com.iam.security.AccessProfileService;
import com.miniGaj.com.iam.service.AuditService;

import lombok.RequiredArgsConstructor;

/** Roles and their permission sets. Roles are data: new ones can be created at runtime. */
@Service
@RequiredArgsConstructor
public class AdminRoleService {

	private final RoleRepository roleRepository;
	private final PermissionRepository permissionRepository;
	private final RolePermissionRepository rolePermissionRepository;
	private final UserRoleRepository userRoleRepository;
	private final PrivilegeGuard guard;
	private final AccessProfileService accessProfileService;
	private final AuditService auditService;

	@Transactional(readOnly = true)
	public List<RoleView> list() {
		List<Role> roles = roleRepository.findAllByOrderByNameAsc();
		Map<Long, List<RolePermission>> permissions = rolePermissionRepository
				.findByRoleIdsWithPermission(roles.stream().map(Role::getId).toList()).stream()
				.collect(Collectors.groupingBy(rp -> rp.getRole().getId()));
		return roles.stream().map(r -> view(r, permissions.getOrDefault(r.getId(), List.of()))).toList();
	}

	@Transactional(readOnly = true)
	public RoleView get(Long roleId) {
		Role role = load(roleId);
		return view(role, permissionsOf(role));
	}

	@Transactional
	public RoleView create(Long actorId, CreateRoleRequest request) {
		if (roleRepository.existsByNameIgnoreCase(request.name())) {
			throw new ApiException(ErrorCode.CONFLICT, "A role named " + request.name() + " already exists");
		}
		UserType userType = request.userType() == null ? UserType.BACK_OFFICE : request.userType();
		if (userType == UserType.SYSTEM) {
			throw new ApiException(ErrorCode.VALIDATION_FAILED, "SYSTEM roles cannot be created");
		}
		Map<Permission, PermissionScope> wanted = resolve(request.permissionIds(), request.permissions());
		checkGrantable(actorId, userType, wanted);

		Role role = new Role();
		role.setName(request.name());
		role.setDescription(request.description());
		role.setUserType(userType);
		role.setStatus(RecordStatus.ACTIVE);
		role = roleRepository.save(role);
		for (Map.Entry<Permission, PermissionScope> e : wanted.entrySet()) {
			rolePermissionRepository.save(link(role, e.getKey(), e.getValue()));
		}
		auditService.record(actorId, AuditAction.ROLE_CREATED, "ROLE", role.getId(), null, Map.of(
				"name", role.getName(), "userType", userType, "permissions", describe(wanted)));
		return get(role.getId());
	}

	@Transactional
	public RoleView update(Long actorId, Long roleId, UpdateRoleRequest request) {
		Role role = load(roleId);
		guard.ensureCanEditRole(actorId, role);
		if (!role.getName().equals(request.name())) {
			if (role.isSystemRole()) {
				throw new ApiException(ErrorCode.CONFLICT, "System roles cannot be renamed");
			}
			if (roleRepository.existsByNameIgnoreCase(request.name())) {
				throw new ApiException(ErrorCode.CONFLICT, "A role named " + request.name() + " already exists");
			}
		}
		Map<String, Object> before = Map.of("name", role.getName(), "description", String.valueOf(role.getDescription()),
				"status", role.getStatus());
		boolean statusChanged = role.getStatus() != request.status();
		role.setName(request.name());
		role.setDescription(request.description());
		role.setStatus(request.status());
		auditService.record(actorId, AuditAction.ROLE_UPDATED, "ROLE", role.getId(), before, Map.of(
				"name", role.getName(), "description", String.valueOf(role.getDescription()), "status", role.getStatus()));
		if (statusChanged) {
			accessProfileService.evictAll();
		}
		return get(role.getId());
	}

	@Transactional
	public void delete(Long actorId, Long roleId) {
		Role role = load(roleId);
		if (role.isSystemRole()) {
			throw new ApiException(ErrorCode.CONFLICT, "System roles cannot be deleted");
		}
		guard.ensureCanEditRole(actorId, role);
		long holders = userRoleRepository.countByRole_Id(role.getId());
		if (holders > 0) {
			throw new ApiException(ErrorCode.CONFLICT, "Role is assigned to " + holders + " user(s); remove it first");
		}
		auditService.record(actorId, AuditAction.ROLE_DELETED, "ROLE", role.getId(),
				Map.of("name", role.getName(), "permissions", scopes(permissionsOf(role))), null);
		rolePermissionRepository.deleteAll(permissionsOf(role));
		roleRepository.delete(role);
	}

	/** Replaces the role's permission set; affects every holder immediately. */
	@Transactional
	public RoleView replacePermissions(Long actorId, Long roleId, List<Long> permissionIds,
			List<ScopedPermission> scoped) {
		Role role = load(roleId);
		guard.ensureCanEditRole(actorId, role);
		Map<Permission, PermissionScope> wanted = resolve(permissionIds, scoped);

		Map<Long, RolePermission> current = permissionsOf(role).stream()
				.collect(Collectors.toMap(rp -> rp.getPermission().getId(), Function.identity()));
		Map<String, PermissionScope> before = scopes(current.values());

		// Only additions and widened scopes need the "you must hold it" check; removals reduce access.
		Map<Permission, PermissionScope> increases = new LinkedHashMap<>();
		wanted.forEach((permission, scope) -> {
			RolePermission existing = current.get(permission.getId());
			if (existing == null || existing.getScope().compareTo(scope) < 0) {
				increases.put(permission, scope);
			}
		});
		checkGrantable(actorId, role.getUserType(), increases);

		for (Map.Entry<Permission, PermissionScope> e : wanted.entrySet()) {
			RolePermission existing = current.remove(e.getKey().getId());
			if (existing == null) {
				rolePermissionRepository.save(link(role, e.getKey(), e.getValue()));
			} else if (existing.getScope() != e.getValue()) {
				existing.setScope(e.getValue());
			}
		}
		rolePermissionRepository.deleteAll(current.values());

		auditService.record(actorId, AuditAction.ROLE_UPDATED, "ROLE", role.getId(), Map.of("permissions", before),
				Map.of("permissions", describe(wanted)));
		accessProfileService.evictAll();
		return get(role.getId());
	}

	// ------------------------------------------------------------------

	private void checkGrantable(Long actorId, UserType roleType, Map<Permission, PermissionScope> permissions) {
		permissions.forEach((permission, scope) -> {
			if (roleType == UserType.CUSTOMER) {
				guard.ensureCustomerSafe(permission);
			}
			guard.ensureCanGrant(actorId, permission, scope);
		});
	}

	/** Merges "permissionIds" (scope ALL) and scoped entries; rejects duplicates and unknown ids. */
	private Map<Permission, PermissionScope> resolve(List<Long> permissionIds, List<ScopedPermission> scoped) {
		Map<Long, PermissionScope> requested = new LinkedHashMap<>();
		if (permissionIds != null) {
			permissionIds.forEach(id -> put(requested, id, PermissionScope.ALL));
		}
		if (scoped != null) {
			scoped.forEach(sp -> put(requested, sp.permissionId(), sp.scope()));
		}
		Set<Long> ids = new HashSet<>(requested.keySet());
		Map<Long, Permission> found = permissionRepository.findAllById(ids).stream()
				.collect(Collectors.toMap(Permission::getId, Function.identity()));
		if (found.size() != ids.size()) {
			throw new ApiException(ErrorCode.PERMISSION_NOT_FOUND);
		}
		Map<Permission, PermissionScope> result = new LinkedHashMap<>();
		requested.forEach((id, scope) -> result.put(found.get(id), scope));
		return result;
	}

	private static void put(Map<Long, PermissionScope> requested, Long id, PermissionScope scope) {
		if (requested.putIfAbsent(id, scope) != null) {
			throw new ApiException(ErrorCode.VALIDATION_FAILED, "Permission " + id + " is listed more than once");
		}
	}

	private Role load(Long roleId) {
		return roleRepository.findById(roleId).orElseThrow(() -> new ApiException(ErrorCode.ROLE_NOT_FOUND));
	}

	private List<RolePermission> permissionsOf(Role role) {
		return rolePermissionRepository.findByRoleIdsWithPermission(List.of(role.getId()));
	}

	private static RolePermission link(Role role, Permission permission, PermissionScope scope) {
		RolePermission rp = new RolePermission();
		rp.setRole(role);
		rp.setPermission(permission);
		rp.setScope(scope);
		return rp;
	}

	private static Map<String, PermissionScope> scopes(java.util.Collection<RolePermission> rps) {
		Map<String, PermissionScope> map = new java.util.TreeMap<>();
		rps.forEach(rp -> map.put(rp.getPermission().getCode(), rp.getScope()));
		return map;
	}

	private static Map<String, PermissionScope> describe(Map<Permission, PermissionScope> permissions) {
		Map<String, PermissionScope> map = new java.util.TreeMap<>();
		permissions.forEach((p, s) -> map.put(p.getCode(), s));
		return map;
	}

	private RoleView view(Role role, List<RolePermission> permissions) {
		return new RoleView(role.getId(), role.getName(), role.getDescription(), role.getUserType(), role.getStatus(),
				role.isSystemRole(), role.isPrivileged(), userRoleRepository.countByRole_Id(role.getId()),
				permissions.stream()
						.map(rp -> new RolePermissionView(rp.getPermission().getId(), rp.getPermission().getCode(),
								rp.getPermission().getModule(), rp.getScope()))
						.sorted((a, b) -> a.code().compareTo(b.code()))
						.toList(),
				role.getCreatedAt(), role.getUpdatedAt());
	}
}
