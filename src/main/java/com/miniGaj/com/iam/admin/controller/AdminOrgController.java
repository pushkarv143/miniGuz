package com.miniGaj.com.iam.admin.controller;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.miniGaj.com.iam.admin.dto.OrgDtos.BranchView;
import com.miniGaj.com.iam.admin.dto.OrgDtos.CreateBranchRequest;
import com.miniGaj.com.iam.admin.dto.OrgDtos.CreateTeamRequest;
import com.miniGaj.com.iam.admin.dto.OrgDtos.TeamView;
import com.miniGaj.com.iam.admin.service.OrgAdminService;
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
@RequestMapping("/api/v1/admin/branches")
@RequiredArgsConstructor
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "Admin: branches & teams", description = "Organisation units used by TEAM / BRANCH scopes")
public class AdminOrgController {

	private final OrgAdminService service;

	@Operation(summary = "List branches")
	@RequirePermission(PermissionCodes.USER_VIEW)
	@GetMapping
	public ApiResponse<List<BranchView>> branches() {
		return ApiResponse.ok(service.branches());
	}

	@Operation(summary = "Create branch")
	@RequirePermission(PermissionCodes.SETTINGS_UPDATE)
	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	public ApiResponse<BranchView> createBranch(@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser caller,
			@Valid @RequestBody CreateBranchRequest request) {
		return ApiResponse.ok(service.createBranch(caller.userId(), request));
	}

	@Operation(summary = "List teams of a branch")
	@RequirePermission(PermissionCodes.USER_VIEW)
	@GetMapping("/{branchId}/teams")
	public ApiResponse<List<TeamView>> teams(@PathVariable Long branchId) {
		return ApiResponse.ok(service.teams(branchId));
	}

	@Operation(summary = "Create team in a branch")
	@RequirePermission(PermissionCodes.SETTINGS_UPDATE)
	@PostMapping("/{branchId}/teams")
	@ResponseStatus(HttpStatus.CREATED)
	public ApiResponse<TeamView> createTeam(@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser caller,
			@PathVariable Long branchId, @Valid @RequestBody CreateTeamRequest request) {
		return ApiResponse.ok(service.createTeam(caller.userId(), branchId, request));
	}
}
