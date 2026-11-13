package com.miniGaj.com.iam.admin.dto;

import com.miniGaj.com.iam.enums.RecordStatus;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public final class PermissionAdminDtos {

	private PermissionAdminDtos() {
	}

	public record CreatePermissionRequest(
			@Schema(example = "LEAD_EXPORT") @NotBlank @Pattern(regexp = "^[A-Z][A-Z0-9]*(_[A-Z0-9]+)+$", message = "must be RESOURCE_ACTION in UPPER_SNAKE_CASE") String code,
			@NotBlank @Size(max = 128) String name,
			@Schema(example = "LEAD") @NotBlank @Pattern(regexp = "^[A-Z][A-Z_]{0,31}$") String module,
			@Schema(example = "EXPORT") @NotBlank @Pattern(regexp = "^[A-Z][A-Z_]{0,31}$") String action,
			@Size(max = 255) String description) {
	}

	/** Code, module and action are immutable once created (code is referenced from code). */
	public record UpdatePermissionRequest(
			@NotBlank @Size(max = 128) String name,
			@Size(max = 255) String description,
			@NotNull RecordStatus status) {
	}

	public record PermissionView(Long id, String code, String name, String module, String action, String description,
			RecordStatus status) {
	}
}
