package com.miniGaj.com.iam.admin.controller;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.data.domain.Sort;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.miniGaj.com.iam.admin.dto.SecurityAdminDtos.AdminSessionView;
import com.miniGaj.com.iam.admin.dto.SecurityAdminDtos.LoginAttemptView;
import com.miniGaj.com.iam.admin.dto.UserAdminDtos.CreateUserRequest;
import com.miniGaj.com.iam.admin.dto.UserAdminDtos.RoleIdsRequest;
import com.miniGaj.com.iam.admin.dto.UserAdminDtos.UpdateUserRequest;
import com.miniGaj.com.iam.admin.dto.UserAdminDtos.UserDetail;
import com.miniGaj.com.iam.admin.dto.UserAdminDtos.UserFilter;
import com.miniGaj.com.iam.admin.dto.UserAdminDtos.UserPermissionsRequest;
import com.miniGaj.com.iam.admin.dto.UserAdminDtos.UserSummary;
import com.miniGaj.com.iam.admin.service.AdminUserService;
import com.miniGaj.com.iam.api.ApiResponse;
import com.miniGaj.com.iam.api.PageRequests;
import com.miniGaj.com.iam.api.PageResponse;
import com.miniGaj.com.iam.enums.UserStatus;
import com.miniGaj.com.iam.enums.UserType;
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
@RequestMapping("/api/v1/admin/users")
@RequiredArgsConstructor
@SecurityRequirement(name = "bearerAuth")
@Tag(name = "Admin: users", description = "Back-office onboarding, account status, roles, permissions and sessions")
public class AdminUserController {

	private final AdminUserService service;

	@Operation(summary = "List users", description = "Paged, searchable. Deleted users only with status=DELETED. Requires USER_VIEW (scoped).")
	@RequirePermission(PermissionCodes.USER_VIEW)
	@GetMapping
	public ApiResponse<PageResponse<UserSummary>> list(
			@RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size,
			@Parameter(description = "createdAt|email|firstName|lastName|lastLoginAt|status, optionally ',asc'") @RequestParam(required = false) String sort,
			@Parameter(description = "Matches email, first or last name") @RequestParam(required = false) String search,
			@RequestParam(required = false) UserStatus status,
			@RequestParam(required = false) UserType userType,
			@RequestParam(required = false) Long roleId,
			@RequestParam(required = false) Long branchId,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant createdFrom,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant createdTo) {
		return ApiResponse.ok(service.list(
				new UserFilter(search, status, userType, roleId, branchId, createdFrom, createdTo),
				PageRequests.of(page, size, sort, AdminUserService.SORTABLE, Sort.by(Sort.Direction.DESC, "createdAt"))));
	}

	@Operation(summary = "Get user", description = "Profile, roles, overrides and effective permissions.")
	@RequirePermission(PermissionCodes.USER_VIEW)
	@GetMapping("/{userId}")
	public ApiResponse<UserDetail> get(@PathVariable Long userId) {
		return ApiResponse.ok(service.get(userId));
	}

	@Operation(summary = "Create / invite back-office user", description = "Creates the user in PENDING_INVITATION and emails an activation link.")
	@RequirePermission(PermissionCodes.USER_CREATE)
	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	public ApiResponse<UserDetail> create(@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser caller,
			@Valid @RequestBody CreateUserRequest request) {
		return ApiResponse.ok("User created and invitation sent", service.create(caller.userId(), request));
	}

	@Operation(summary = "Update user profile / branch / team")
	@RequirePermission(PermissionCodes.USER_UPDATE)
	@PutMapping("/{userId}")
	public ApiResponse<UserDetail> update(@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser caller,
			@PathVariable Long userId, @Valid @RequestBody UpdateUserRequest request) {
		return ApiResponse.ok(service.update(caller.userId(), userId, request));
	}

	@Operation(summary = "Activate user")
	@RequirePermission(PermissionCodes.USER_UPDATE)
	@PatchMapping("/{userId}/activate")
	public ApiResponse<UserSummary> activate(@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser caller,
			@PathVariable Long userId) {
		return ApiResponse.ok(service.activate(caller.userId(), userId));
	}

	@Operation(summary = "Deactivate user", description = "Signs the user out everywhere.")
	@RequirePermission(PermissionCodes.USER_UPDATE)
	@PatchMapping("/{userId}/deactivate")
	public ApiResponse<UserSummary> deactivate(@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser caller,
			@PathVariable Long userId) {
		return ApiResponse.ok(service.deactivate(caller.userId(), userId));
	}

	@Operation(summary = "Lock user", description = "Admin lock; signs the user out everywhere.")
	@RequirePermission(PermissionCodes.USER_UPDATE)
	@PatchMapping("/{userId}/lock")
	public ApiResponse<UserSummary> lock(@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser caller,
			@PathVariable Long userId) {
		return ApiResponse.ok(service.lock(caller.userId(), userId));
	}

	@Operation(summary = "Unlock user", description = "Lifts an admin lock and/or a brute-force lock.")
	@RequirePermission(PermissionCodes.USER_UPDATE)
	@PatchMapping("/{userId}/unlock")
	public ApiResponse<UserSummary> unlock(@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser caller,
			@PathVariable Long userId) {
		return ApiResponse.ok(service.unlock(caller.userId(), userId));
	}

	@Operation(summary = "Delete user (soft)", description = "Keeps history and audit trail; the account can no longer be used.")
	@RequirePermission(PermissionCodes.USER_DELETE)
	@DeleteMapping("/{userId}")
	public ApiResponse<Void> delete(@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser caller,
			@PathVariable Long userId) {
		service.delete(caller.userId(), userId);
		return ApiResponse.message("User deleted");
	}

	@Operation(summary = "Replace user roles")
	@RequirePermission(PermissionCodes.USER_ROLE_ASSIGN)
	@PutMapping("/{userId}/roles")
	public ApiResponse<UserDetail> replaceRoles(@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser caller,
			@PathVariable Long userId, @Valid @RequestBody RoleIdsRequest request) {
		return ApiResponse.ok(service.replaceRoles(caller.userId(), userId, request.roleIds()));
	}

	@Operation(summary = "Replace user permission overrides", description = "Explicit ALLOW (optionally scoped) and DENY. DENY always wins.")
	@RequirePermission(PermissionCodes.USER_PERMISSION_ASSIGN)
	@PutMapping("/{userId}/permissions")
	public ApiResponse<UserDetail> replacePermissions(
			@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser caller,
			@PathVariable Long userId, @Valid @RequestBody UserPermissionsRequest request) {
		return ApiResponse.ok(service.replacePermissions(caller.userId(), userId, request.permissions()));
	}

	@Operation(summary = "Resend invitation")
	@RequirePermission(PermissionCodes.USER_CREATE)
	@PostMapping("/{userId}/resend-invitation")
	public ApiResponse<Void> resendInvitation(@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser caller,
			@PathVariable Long userId) {
		service.resendInvitation(caller.userId(), userId);
		return ApiResponse.message("Invitation sent");
	}

	@Operation(summary = "Send password reset email", description = "The admin never sees or chooses the password.")
	@RequirePermission(PermissionCodes.USER_UPDATE)
	@PostMapping("/{userId}/reset-password")
	public ApiResponse<Void> resetPassword(@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser caller,
			@PathVariable Long userId) {
		service.sendPasswordReset(caller.userId(), userId);
		return ApiResponse.message("Password reset email sent");
	}

	@Operation(summary = "Force password change at next request")
	@RequirePermission(PermissionCodes.USER_UPDATE)
	@PatchMapping("/{userId}/force-password-change")
	public ApiResponse<UserSummary> forcePasswordChange(
			@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser caller, @PathVariable Long userId) {
		return ApiResponse.ok(service.forcePasswordChange(caller.userId(), userId));
	}

	@Operation(summary = "Active sessions of a user")
	@RequirePermission(PermissionCodes.USER_SESSION_VIEW)
	@GetMapping("/{userId}/sessions")
	public ApiResponse<List<AdminSessionView>> sessions(@PathVariable Long userId) {
		return ApiResponse.ok(service.sessions(userId));
	}

	@Operation(summary = "Revoke one session of a user")
	@RequirePermission(PermissionCodes.USER_SESSION_REVOKE)
	@DeleteMapping("/{userId}/sessions/{sessionId}")
	public ApiResponse<Void> revokeSession(@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser caller,
			@PathVariable Long userId, @PathVariable UUID sessionId) {
		service.revokeSession(caller.userId(), userId, sessionId);
		return ApiResponse.message("Session revoked");
	}

	@Operation(summary = "Revoke all sessions of a user")
	@RequirePermission(PermissionCodes.USER_SESSION_REVOKE)
	@DeleteMapping("/{userId}/sessions")
	public ApiResponse<Map<String, Integer>> revokeAllSessions(
			@Parameter(hidden = true) @AuthenticationPrincipal AuthenticatedUser caller, @PathVariable Long userId) {
		return ApiResponse.ok(Map.of("sessionsRevoked", service.revokeAllSessions(caller.userId(), userId)));
	}

	@Operation(summary = "Login history of a user")
	@RequirePermission(PermissionCodes.USER_SESSION_VIEW)
	@GetMapping("/{userId}/login-history")
	public ApiResponse<PageResponse<LoginAttemptView>> loginHistory(@PathVariable Long userId,
			@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
		return ApiResponse.ok(service.loginHistory(userId,
				PageRequests.of(page, size, null, Map.of(), Sort.by(Sort.Direction.DESC, "createdAt"))));
	}
}
