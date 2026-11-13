package com.miniGaj.com.iam.admin.dto;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.miniGaj.com.iam.enums.PermissionEffect;
import com.miniGaj.com.iam.enums.PermissionScope;
import com.miniGaj.com.iam.enums.UserStatus;
import com.miniGaj.com.iam.enums.UserType;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Request / response shapes of the admin user-management API. */
public final class UserAdminDtos {

	private UserAdminDtos() {
	}

	@Schema(description = "Creates a back-office user in PENDING_INVITATION and emails an invitation")
	public record CreateUserRequest(
			@Schema(example = "Rahul") @NotBlank @Size(max = 100) String firstName,
			@Schema(example = "Sharma") @Size(max = 100) String lastName,
			@Schema(example = "rahul@company.com") @NotBlank @Email @Size(max = 254) String email,
			@Schema(example = "+919999999999") @Pattern(regexp = "^\\+?[0-9 ()-]{7,20}$") String phone,
			@Schema(example = "[2]") List<@NotNull Long> roleIds,
			@Schema(description = "Extra permissions granted as user-level ALLOW (scope ALL)") List<@NotNull Long> permissionIds,
			Long branchId,
			Long teamId) {
	}

	public record UpdateUserRequest(
			@NotBlank @Size(max = 100) String firstName,
			@Size(max = 100) String lastName,
			@Pattern(regexp = "^\\+?[0-9 ()-]{7,20}$") String phone,
			Long branchId,
			Long teamId) {
	}

	public record RoleIdsRequest(@NotNull List<@NotNull Long> roleIds) {
	}

	public record UserPermissionsRequest(@NotNull List<@Valid @NotNull PermissionGrant> permissions) {
	}

	public record PermissionGrant(
			@NotNull Long permissionId,
			@NotNull PermissionEffect effect,
			@Schema(description = "Only for ALLOW; omit to keep the role scope (or ALL)") PermissionScope scope) {
	}

	public record RoleRef(Long id, String name) {
	}

	public record OverrideView(Long permissionId, String code, PermissionEffect effect, PermissionScope scope) {
	}

	public record UserSummary(
			Long id,
			String firstName,
			String lastName,
			String email,
			String phone,
			UserType userType,
			UserStatus status,
			boolean emailVerified,
			boolean temporarilyLocked,
			List<String> roles,
			Long branchId,
			Long teamId,
			Instant lastLoginAt,
			Instant createdAt) {
	}

	public record UserDetail(
			UserSummary user,
			boolean forcePasswordChange,
			int failedLoginAttempts,
			Instant lockedUntil,
			List<RoleRef> roles,
			List<OverrideView> overrides,
			Set<String> effectivePermissions,
			Map<String, PermissionScope> scopes) {
	}

	/** Query filters of GET /admin/users (all optional). */
	public record UserFilter(
			String search,
			UserStatus status,
			UserType userType,
			Long roleId,
			Long branchId,
			Instant createdFrom,
			Instant createdTo) {
	}
}
