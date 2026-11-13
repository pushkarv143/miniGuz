package com.miniGaj.com.iam.admin.service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.miniGaj.com.iam.admin.dto.PermissionAdminDtos.CreatePermissionRequest;
import com.miniGaj.com.iam.admin.dto.PermissionAdminDtos.PermissionView;
import com.miniGaj.com.iam.admin.dto.PermissionAdminDtos.UpdatePermissionRequest;
import com.miniGaj.com.iam.entity.Permission;
import com.miniGaj.com.iam.entity.Role;
import com.miniGaj.com.iam.entity.RolePermission;
import com.miniGaj.com.iam.enums.AuditAction;
import com.miniGaj.com.iam.enums.PermissionScope;
import com.miniGaj.com.iam.enums.RecordStatus;
import com.miniGaj.com.iam.exception.ApiException;
import com.miniGaj.com.iam.exception.ErrorCode;
import com.miniGaj.com.iam.repository.PermissionRepository;
import com.miniGaj.com.iam.repository.RolePermissionRepository;
import com.miniGaj.com.iam.repository.RoleRepository;
import com.miniGaj.com.iam.security.AccessProfileService;
import com.miniGaj.com.iam.service.AuditService;

import lombok.RequiredArgsConstructor;

/**
 * The permission catalogue. Codes are immutable (code references them). New
 * permissions are granted to privileged roles (SUPER_ADMIN) automatically so
 * "full access" stays full; everyone else gets them via role / user grants.
 */
@Service
@RequiredArgsConstructor
public class AdminPermissionService {

	private final PermissionRepository permissionRepository;
	private final RoleRepository roleRepository;
	private final RolePermissionRepository rolePermissionRepository;
	private final PrivilegeGuard guard;
	private final AccessProfileService accessProfileService;
	private final AuditService auditService;

	/** Grouped by module (USER, ROLE, PROPERTY, LEAD, ...). */
	@Transactional(readOnly = true)
	public Map<String, List<PermissionView>> listByModule() {
		Map<String, List<PermissionView>> grouped = new LinkedHashMap<>();
		for (Permission p : permissionRepository.findAllByOrderByModuleAscCodeAsc()) {
			grouped.computeIfAbsent(p.getModule(), m -> new java.util.ArrayList<>()).add(view(p));
		}
		return grouped;
	}

	@Transactional(readOnly = true)
	public PermissionView get(Long permissionId) {
		return view(load(permissionId));
	}

	@Transactional
	public PermissionView create(Long actorId, CreatePermissionRequest request) {
		if (permissionRepository.existsByCode(request.code())) {
			throw new ApiException(ErrorCode.CONFLICT, "Permission " + request.code() + " already exists");
		}
		Permission permission = new Permission();
		permission.setCode(request.code());
		permission.setName(request.name());
		permission.setModule(request.module());
		permission.setAction(request.action());
		permission.setDescription(request.description());
		permission.setStatus(RecordStatus.ACTIVE);
		permission = permissionRepository.save(permission);

		for (Role role : roleRepository.findByPrivilegedTrue()) {
			RolePermission rp = new RolePermission();
			rp.setRole(role);
			rp.setPermission(permission);
			rp.setScope(PermissionScope.ALL);
			rolePermissionRepository.save(rp);
		}
		auditService.record(actorId, AuditAction.PERMISSION_CREATED, "PERMISSION", permission.getCode(), null,
				Map.of("code", permission.getCode(), "module", permission.getModule(), "action", permission.getAction()));
		accessProfileService.evictAll();
		return view(permission);
	}

	@Transactional
	public PermissionView update(Long actorId, Long permissionId, UpdatePermissionRequest request) {
		Permission permission = load(permissionId);
		// Disabling a permission is a way of taking it away from everyone: only holders may do it.
		guard.ensureCanGrant(actorId, permission, PermissionScope.ALL);
		Map<String, Object> before = Map.of("name", permission.getName(),
				"description", String.valueOf(permission.getDescription()), "status", permission.getStatus());
		boolean statusChanged = permission.getStatus() != request.status();
		permission.setName(request.name());
		permission.setDescription(request.description());
		permission.setStatus(request.status());
		auditService.record(actorId, AuditAction.PERMISSION_UPDATED, "PERMISSION", permission.getCode(), before,
				Map.of("name", permission.getName(), "description", String.valueOf(permission.getDescription()),
						"status", permission.getStatus()));
		if (statusChanged) {
			accessProfileService.evictAll();
		}
		return view(permission);
	}

	private Permission load(Long permissionId) {
		return permissionRepository.findById(permissionId)
				.orElseThrow(() -> new ApiException(ErrorCode.PERMISSION_NOT_FOUND));
	}

	private static PermissionView view(Permission p) {
		return new PermissionView(p.getId(), p.getCode(), p.getName(), p.getModule(), p.getAction(),
				p.getDescription(), p.getStatus());
	}
}
