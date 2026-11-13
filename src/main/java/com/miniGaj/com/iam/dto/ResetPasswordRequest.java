package com.miniGaj.com.iam.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ResetPasswordRequest(
		@NotBlank @Size(max = 256) String token,
		@Schema(example = "NewStrongPassword@123") @NotBlank @Size(max = 128) String newPassword) {
}
