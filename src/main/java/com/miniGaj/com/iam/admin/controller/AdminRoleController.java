package com.miniGaj.com.iam.admin.controller;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.miniGaj.com.iam.admin.dto.RoleAdminDtos.CreateRoleRequest;
import com.miniGaj.com.iam.admin.dto.RoleAdminDtos.RolePermissionsRequest;
import com.miniGaj.com.iam.admin.dto.RoleAdminDtos.RoleView;
import com.miniGaj.com.iam.admin.dto.RoleAdminDtos.UpdateRoleRequest;
import com.miniGaj.com.iam.admin.service.AdminRoleService;
import com.miniGaj.com.iam.api.ApiResponse;
import com.miniGaj.com.iam.security.AuthenticatedUser;
import com.miniGaj.com.iam.security.PermissionCodes;
import com.miniGaj.com.iam.security.RequirePermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/v1/admin/roles")
@RequiredArgsConstructor
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "Admin: roles", description = "Database-driven roles and their scoped permissions")
public class AdminRoleController {

	private final AdminRoleService service;

	@Operation(summary = "List roles with permissions and holder counts")
	@RequirePermission(PermissionCodes.ROLE_VIEW)
	@GetMapping
	public ApiResponse<List<RoleView>> list() {
		return ApiResponse.ok(service.list());
	}

	@Operation(summary = "Get role")
	@RequirePermission(PermissionCodes.ROLE_VIEW)
	@GetMapping("/{roleId}")
	public ApiResponse<RoleView> get(@PathVariable Long roleId) {
		return ApiResponse.ok(service.get(roleId));
	}

	@Operation(summary = "Create role", description = "You can only include permissions you hold yourself, at no wider scope.")
	@RequirePermission(PermissionCodes.ROLE_CREATE)
	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	public ApiResponse<RoleView> create(@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser caller,
			@Valid @RequestBody CreateRoleRequest request) {
		return ApiResponse.ok(service.create(caller.userId(), request));
	}

	@Operation(summary = "Update role name / description / status", description = "System roles cannot be renamed.")
	@RequirePermission(PermissionCodes.ROLE_UPDATE)
	@PutMapping("/{roleId}")
	public ApiResponse<RoleView> update(@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser caller,
			@PathVariable Long roleId, @Valid @RequestBody UpdateRoleRequest request) {
		return ApiResponse.ok(service.update(caller.userId(), roleId, request));
	}

	@Operation(summary = "Delete role", description = "Only non-system roles with no holders.")
	@RequirePermission(PermissionCodes.ROLE_DELETE)
	@DeleteMapping("/{roleId}")
	public ApiResponse<Void> delete(@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser caller,
			@PathVariable Long roleId) {
		service.delete(caller.userId(), roleId);
		return ApiResponse.message("Role deleted");
	}

	@Operation(summary = "Replace role permissions", description = "permissionIds get scope ALL; use permissions[] for explicit scopes.")
	@RequirePermission(PermissionCodes.ROLE_UPDATE)
	@PutMapping("/{roleId}/permissions")
	public ApiResponse<RoleView> replacePermissions(
			@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser caller,
			@PathVariable Long roleId, @Valid @RequestBody RolePermissionsRequest request) {
		return ApiResponse.ok(service.replacePermissions(caller.userId(), roleId, request.permissionIds(),
				request.permissions()));
	}
}
