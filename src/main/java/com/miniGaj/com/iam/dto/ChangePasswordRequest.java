package com.miniGaj.com.iam.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ChangePasswordRequest(
		@NotBlank @Size(max = 128) String currentPassword,
		@NotBlank @Size(max = 128) String newPassword,
		@Schema(description = "Sign out every other device (default true)") Boolean revokeOtherSessions) {

	public boolean shouldRevokeOtherSessions() {
		return revokeOtherSessions == null || revokeOtherSessions;
	}
}
