package com.miniGaj.com.iam.admin.dto;

import java.time.Instant;
import java.util.List;

import com.miniGaj.com.iam.enums.PermissionScope;
import com.miniGaj.com.iam.enums.RecordStatus;
import com.miniGaj.com.iam.enums.UserType;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public final class RoleAdminDtos {

	private RoleAdminDtos() {
	}

	public static final String NAME_PATTERN = "^[A-Z][A-Z0-9_]{1,63}$";

	public record CreateRoleRequest(
			@Schema(example = "REGIONAL_SALES_HEAD") @NotBlank @Pattern(regexp = NAME_PATTERN, message = "must be UPPER_SNAKE_CASE") String name,
			@Size(max = 255) String description,
			@Schema(description = "Defaults to BACK_OFFICE") UserType userType,
			@Schema(description = "Permissions with scope ALL") List<@NotNull Long> permissionIds,
			@Schema(description = "Permissions with an explicit scope") List<@Valid @NotNull ScopedPermission> permissions) {
	}

	public record UpdateRoleRequest(
			@NotBlank @Pattern(regexp = NAME_PATTERN, message = "must be UPPER_SNAKE_CASE") String name,
			@Size(max = 255) String description,
			@NotNull RecordStatus status) {
	}

	/** Replaces the role's permission set. Either list may be used; permissionIds get scope ALL. */
	public record RolePermissionsRequest(
			List<@NotNull Long> permissionIds,
			List<@Valid @NotNull ScopedPermission> permissions) {
	}

	public record ScopedPermission(@NotNull Long permissionId, @NotNull PermissionScope scope) {
	}

	public record RolePermissionView(Long permissionId, String code, String module, PermissionScope scope) {
	}

	public record RoleView(
			Long id,
			String name,
			String description,
			UserType userType,
			RecordStatus status,
			boolean systemRole,
			boolean privileged,
			long userCount,
			List<RolePermissionView> permissions,
			Instant createdAt,
			Instant updatedAt) {
	}
}
