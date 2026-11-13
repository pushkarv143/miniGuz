package com.miniGaj.com.iam.admin.controller;

import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.miniGaj.com.iam.admin.dto.PermissionAdminDtos.CreatePermissionRequest;
import com.miniGaj.com.iam.admin.dto.PermissionAdminDtos.PermissionView;
import com.miniGaj.com.iam.admin.dto.PermissionAdminDtos.UpdatePermissionRequest;
import com.miniGaj.com.iam.admin.service.AdminPermissionService;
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
@RequestMapping("/api/v1/admin/permissions")
@RequiredArgsConstructor
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "Admin: permissions", description = "The permission catalogue, grouped by module")
public class AdminPermissionController {

	private final AdminPermissionService service;

	@Operation(summary = "List permissions grouped by module")
	@RequirePermission(PermissionCodes.PERMISSION_VIEW)
	@GetMapping
	public ApiResponse<Map<String, List<PermissionView>>> list() {
		return ApiResponse.ok(service.listByModule());
	}

	@Operation(summary = "Get permission")
	@RequirePermission(PermissionCodes.PERMISSION_VIEW)
	@GetMapping("/{permissionId}")
	public ApiResponse<PermissionView> get(@PathVariable Long permissionId) {
		return ApiResponse.ok(service.get(permissionId));
	}

	@Operation(summary = "Create permission", description = "Granted to privileged roles (SUPER_ADMIN) automatically.")
	@RequirePermission(PermissionCodes.PERMISSION_CREATE)
	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	public ApiResponse<PermissionView> create(@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser caller,
			@Valid @RequestBody CreatePermissionRequest request) {
		return ApiResponse.ok(service.create(caller.userId(), request));
	}

	@Operation(summary = "Update permission name / description / status", description = "The code is immutable.")
	@RequirePermission(PermissionCodes.PERMISSION_UPDATE)
	@PutMapping("/{permissionId}")
	public ApiResponse<PermissionView> update(@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser caller,
			@PathVariable Long permissionId, @Valid @RequestBody UpdatePermissionRequest request) {
		return ApiResponse.ok(service.update(caller.userId(), permissionId, request));
	}
}
